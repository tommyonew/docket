package dev.docket.service.store

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.time.Duration

class SendOrderLogIT : SendOrderIT() {
    private val logger = LoggerFactory.getLogger(SendOrderStore::class.java) as Logger
    private val written = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun listen() {
        written.start()
        logger.addAppender(written)
    }

    @AfterEach
    fun stopListening() {
        logger.detachAppender(written)
    }

    private fun lines() = written.list.map { "${it.level} ${it.formattedMessage}" }

    @Test
    fun `each result is one line with the LRN, and a claim is none`() {
        filed("r-1")
        filed("r-2")
        val (first, second) = orders.claim(4)
        orders.finish(first, TryResult.TryLater("the office answered 500"))
        orders.finish(second, TryResult.ForPerson("the office cannot read the declaration"))
        passes(Duration.ofSeconds(1))
        orders.finish(orders.claim(4).single(), TryResult.Received)
        lines() shouldBe listOf(
            "WARN send order DK000000000001 is tried again in 1 s: the office answered 500",
            "WARN send order DK000000000002 is now WITH_PERSON: the office cannot read the declaration",
            "INFO send order DK000000000001 is now RECEIVED",
        )
    }

    @Test
    fun `a result that comes too late says so, and one that fails at its commit says nothing`() {
        filed()
        val claimed = orders.claim(4).single()
        plantError("CONSTRAINT TRIGGER planted AFTER UPDATE ON send_order DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { orders.finish(claimed, TryResult.Received) }
        lines() shouldBe emptyList()
        removePlantedError()
        orders.finish(claimed, TryResult.Received)
        orders.finish(claimed, TryResult.TryLater("planted"))
        lines() shouldBe listOf(
            "INFO send order DK000000000001 is now RECEIVED",
            "WARN send order DK000000000001 belongs to nobody or to another worker now, so this result is not stored",
        )
    }
}
