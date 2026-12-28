package dev.docket.service.grpc

import io.grpc.Status.Code
import io.grpc.StatusException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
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
    private fun <T> run(work: () -> T): T = runBlocking { inDatabase(work) }

    @Test
    fun `an error that can pass is UNAVAILABLE, without its own text`() {
        WORTH_A_SECOND_TRY.forEach { error ->
            withClue(error.javaClass.simpleName) {
                val status = shouldThrow<StatusException> { run { throw error } }.status
                status.code shouldBe Code.UNAVAILABLE
                status.description shouldBe "the database cannot be reached. Send the same request again."
            }
        }
    }

    @Test
    fun `any other error stays what it is, and so does the end of a call`() {
        val others = listOf(DataIntegrityViolationException("planted"), CancellationException("planted"))
        others.forEach { error ->
            shouldThrow<RuntimeException> { run { throw error } }.javaClass shouldBeSameInstanceAs error.javaClass
        }
    }

    @Test
    fun `the thread of the call does not wait for the database`() {
        run { Thread.currentThread() } shouldNotBe Thread.currentThread()
    }
}
