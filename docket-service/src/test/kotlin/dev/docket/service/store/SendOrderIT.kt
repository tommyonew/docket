package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Lrn
import org.junit.jupiter.api.BeforeEach
import java.time.Duration
import java.time.Instant

internal val LEASE: Duration = Duration.ofSeconds(30)

/** One row of `send_order` without its body. */
internal data class OrderRow(
    val status: String,
    val firstSentAt: Instant?,
    val attempts: Int,
    val nextTryAt: Instant?,
    val leasedUntil: Instant?,
    val lastProblem: String?,
)

/** Filed declarations and what their send orders look like. */
abstract class SendOrderIT : StoreIT() {
    protected val orders = SendOrderStore(SendOrderRows(jdbc), transactions, clock, LEASE)

    @BeforeEach
    fun startAtTen() {
        clock.time = NOW
    }

    protected fun filed(request: String = "r-1"): Lrn = file(ready(request))

    private fun file(id: DeclarationId): Lrn {
        check(store.file(id, TOTAL, ALEX) is FileResult.Filed) { "the invented declaration can be filed" }
        return Lrn(id)
    }

    internal fun order(lrn: Lrn): OrderRow =
        jdbc.sql("SELECT * FROM send_order WHERE lrn = :lrn").param("lrn", lrn.text).query { row, _ ->
            OrderRow(
                status = row.text("status"),
                firstSentAt = row.timeOrNull("first_sent_at"),
                attempts = row.getInt("attempts"),
                nextTryAt = row.timeOrNull("next_try_at"),
                leasedUntil = row.timeOrNull("leased_until"),
                lastProblem = row.textOrNull("last_problem"),
            )
        }.single()

    protected fun statuses(): List<String> =
        jdbc.sql("SELECT status FROM send_order ORDER BY lrn").query(String::class.java).list().filterNotNull()

    protected fun passes(time: Duration) {
        clock.time = clock.time.plus(time)
    }
}
