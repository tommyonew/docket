package dev.docket.service.store

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import dev.docket.service.office.NoticeId
import dev.docket.service.office.newNotice
import dev.docket.service.office.noticeJson
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory

class NoticeLogIT : SendOrderIT() {
    private val logger = LoggerFactory.getLogger(NoticeStore::class.java) as Logger
    private val written = ListAppender<ILoggingEvent>()
    private val notices =
        NoticeStore(NoticeRows(jdbc), DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, clock)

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
    fun `each change is one line with its ids, and one that still waits is none`() {
        filed()
        val news = listOf("RELEASED", "ACCEPTED", "RELEASED", "ACCEPTED", "REFUSED")
        notices.collect(news.mapIndexed { index, kind -> newNotice(noticeJson(index + 1L, kind)) })
        listOf(1, 1, 2, 3, 4, 5).forEach { notices.apply(NoticeId("n-$it")) }
        lines() shouldBe listOf(
            "INFO send order DK000000000001 is now RECEIVED because of notice n-1",
            "INFO declaration 1 is now ACCEPTED because of notice n-2",
            "INFO declaration 1 is now RELEASED because of notice n-3",
            "INFO notice n-4 is now REPEATED",
            "WARN notice n-5 is now CONFLICT: the office refused it, but it was accepted before",
        )
    }

    @Test
    fun `a change that fails at its commit says nothing`() {
        filed()
        notices.collect(listOf(newNotice(noticeJson(1, "ACCEPTED"))))
        plantError("CONSTRAINT TRIGGER planted AFTER UPDATE ON notice DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { notices.apply(NoticeId("n-1")) }
        lines() shouldBe emptyList()
    }
}
