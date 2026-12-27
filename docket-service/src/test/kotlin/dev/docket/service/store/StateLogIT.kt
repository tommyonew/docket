package dev.docket.service.store

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory

class StateLogIT : StoreIT() {
    private val logger = LoggerFactory.getLogger(DeclarationStore::class.java) as Logger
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

    @Test
    fun `each change is one line with the id and the state, and nothing else is logged`() {
        val id = ready()
        store.file(id, TOTAL, ALEX)
        store.file(id, TOTAL, ALEX)
        store.create(RequestId("r-1"), INVOICE, ALEX)
        written.list.map { it.formattedMessage } shouldBe listOf(
            "declaration 1 is now DRAFT",
            "declaration 1 is now DRAFT",
            "declaration 1 is now READY",
            "declaration 1 is now FILING",
        )
    }

    @Test
    fun `a change that fails at its commit is not logged`() {
        val id = ready()
        written.list.clear()
        plantError("CONSTRAINT TRIGGER planted AFTER INSERT ON history DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { store.create(RequestId("r-2"), INVOICE, ALEX) }
        failsAsPlanted { store.approve(id, 1, APPROVE_TUBES) }
        failsAsPlanted { store.file(id, TOTAL, ALEX) }
        written.list.map { it.formattedMessage } shouldBe emptyList()
        version(id) shouldBe 3
        listOf("declaration", "history", "send_order").map(::count) shouldBe listOf(1, 3, 0)
    }
}
