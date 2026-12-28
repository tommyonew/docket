package dev.docket.service.grpc

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import dev.docket.service.store.StoreIT
import io.grpc.Status.Code
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory

/** INTERNAL: an error of the program, which a second try does not repair. */
class UnexpectedErrorsIT : StoreIT() {
    private val service = ServedInProcess(store)
    private val logger = LoggerFactory.getLogger(UnexpectedErrors::class.java) as Logger
    private val written = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun listen() {
        written.start()
        logger.addAppender(written)
    }

    @AfterEach
    fun stop() {
        logger.detachAppender(written)
        service.close()
        jdbc.sql("ALTER TABLE declaration DROP CONSTRAINT IF EXISTS planted").update()
    }

    private fun onlyLine(): String = written.list.shouldHaveSize(1).single().also { it.throwableProxy shouldBe null }
        .formattedMessage

    @Test
    fun `a row that the database refuses is no reason to try again, and no stored value gets out`() {
        jdbc.sql("ALTER TABLE declaration ADD CONSTRAINT planted CHECK (request_id <> 'r-1')").update()
        val text = service.refused(Code.INTERNAL) { createDeclaration(CREATE) }
        text shouldBe "an error of the program, so a second try will not help"
        val line = onlyLine()
        line shouldContain "CreateDeclaration failed: org.springframework.dao.DataIntegrityViolationException"
        line shouldContain "dev.docket.service.store.DeclarationRows"
        listOf("INV-7", "r-1", "aluminium").forEach { line shouldNotContain it }
        count("declaration") shouldBe 0
    }

    @Test
    fun `a row that cannot be read is named in the log`() {
        service.call { createDeclaration(CREATE) }
        jdbc.sql("UPDATE declaration SET invoice = '{\"secret\": 1}'").update()
        service.refused(Code.INTERNAL) { getDeclaration(get(1)) } shouldNotContain "declaration"
        onlyLine() shouldContain "GetDeclaration failed: java.lang.IllegalStateException: "
        onlyLine() shouldContain "the column invoice of declaration 1 cannot be read"
        onlyLine() shouldNotContain "secret"
    }

    @Test
    fun `an answer that the program meant is not logged`() {
        service.refused(Code.NOT_FOUND) { getDeclaration(get(1)) }
        service.refused(Code.INVALID_ARGUMENT) { getDeclaration(get(0)) }
        written.list shouldHaveSize 0
    }
}
