package dev.docket.service.grpc

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.grpc.Status.Code
import io.grpc.StatusException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.RecoverableDataAccessException
import org.springframework.transaction.CannotCreateTransactionException
import java.util.concurrent.CancellationException

/** After these the same request can work: no connection, no transaction, a deadlock, a connection that broke. */
private val WORTH_A_SECOND_TRY = listOf(
    DataAccessResourceFailureException("planted"),
    CannotCreateTransactionException("planted"),
    CannotAcquireLockException("planted"),
    RecoverableDataAccessException("planted"),
)

class InDatabaseTest {
    private val logger = LoggerFactory.getLogger("dev.docket.service.grpc.InDatabase") as Logger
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

    private fun <T> run(work: () -> T): T = runBlocking { inDatabase(work) }

    @Test
    fun `an error that can pass is UNAVAILABLE, without its own text`() {
        WORTH_A_SECOND_TRY.forEach { error ->
            withClue(error.javaClass.simpleName) {
                val status = shouldThrow<StatusException> { run { throw error } }.status
                status.code shouldBe Code.UNAVAILABLE
                status.description shouldBe "the database cannot be used right now. Send the same request again."
            }
        }
    }

    @Test
    fun `an error that can pass is one line in the log, with its name and not its text`() {
        WORTH_A_SECOND_TRY.forEach { error ->
            written.list.clear()
            shouldThrow<StatusException> { run { throw error } }
            val line = written.list.shouldHaveSize(1).single().formattedMessage
            line shouldContain "the database cannot be used: ${error.javaClass.name}"
            line shouldNotContain "planted"
        }
    }

    @Test
    fun `any other error stays what it is, and so does the end of a call`() {
        val others = listOf(DataIntegrityViolationException("planted"), CancellationException("planted"))
        others.forEach { error ->
            shouldThrow<RuntimeException> { run { throw error } }.javaClass shouldBeSameInstanceAs error.javaClass
        }
        written.list shouldHaveSize 0
    }

    @Test
    fun `the thread of the call does not wait for the database`() {
        run { Thread.currentThread() } shouldNotBe Thread.currentThread()
    }
}
