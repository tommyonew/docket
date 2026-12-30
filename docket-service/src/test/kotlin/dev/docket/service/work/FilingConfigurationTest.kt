package dev.docket.service.work

import com.zaxxer.hikari.HikariDataSource
import dev.docket.service.store.NOW
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.SendOrderStore
import dev.docket.service.store.TestClock
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.support.TransactionOperations
import java.time.Duration

/** Settings that would break a guarantee stop the start of the service. */
class FilingConfigurationTest {
    private val configuration = FilingConfiguration()
    private val clock = TestClock(NOW)
    private val timeout = Duration.ofSeconds(5)

    private fun store(lease: Duration): SendOrderStore {
        val rows = SendOrderRows(JdbcClient.create(HikariDataSource()))
        return configuration.sendOrderStore(rows, TransactionOperations.withoutTransaction(), clock, lease, timeout)
    }

    @Test
    fun `an office on another computer is refused`() {
        shouldNotThrowAny { configuration.officeClient("http://127.0.0.1:9191", timeout) }
        shouldThrow<IllegalArgumentException> { configuration.officeClient("http://customs.example:9191", timeout) }
            .message shouldContain "127.0.0.1"
    }

    @Test
    fun `a client that gives up in less than a second is refused, because it could never get an answer`() {
        shouldNotThrowAny { configuration.officeClient("http://127.0.0.1:9191", Duration.ofSeconds(1)) }
        listOf(Duration.ZERO, Duration.ofMillis(999)).forEach { short ->
            shouldThrow<IllegalArgumentException> { configuration.officeClient("http://127.0.0.1:9191", short) }
        }
    }

    @Test
    fun `a lease must be longer than a question and a sending, or two workers could have the same order`() {
        shouldNotThrowAny { store(Duration.ofSeconds(30)) }
        shouldThrow<IllegalArgumentException> { store(Duration.ofSeconds(10)) }.message shouldContain "lease"
    }

    @Test
    fun `a worker that may do nothing at once is refused, because nothing would ever be sent`() {
        val office = configuration.officeClient("http://127.0.0.1:9191", timeout)
        val orders = store(Duration.ofSeconds(30))
        shouldNotThrowAny { configuration.filingWorker(orders, office, clock, atOnce = 1) }
        shouldThrow<IllegalArgumentException> { configuration.filingWorker(orders, office, clock, atOnce = 0) }
    }
}
