package dev.docket.service.store

import dev.docket.domain.filing.NextStep
import dev.docket.domain.filing.SendOrder
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * A send order that one worker has until [leasedUntil]. [step] is what the worker does first, and [body] is what the
 * office gets, exactly as it was stored.
 */
data class ClaimedOrder(val order: SendOrder, val body: String, val step: NextStep, val leasedUntil: Instant)

/** How one try ended. */
sealed interface TryResult {
    data object Received : TryResult

    data class ForPerson(val why: String) : TryResult

    data class TryLater(val problem: String) : TryResult
}

/** What a worker does with the send orders. Each change is one transaction, and no call to the office is inside it. */
class SendOrderStore(
    private val sendOrders: SendOrderRows,
    private val transactions: TransactionOperations,
    private val clock: Clock,
    private val lease: Duration,
) {
    /** TX-4 */
    fun claim(limit: Int): List<ClaimedOrder> = TODO("$sendOrders $transactions $clock $lease $limit")

    /** TX-5 */
    fun finish(claimed: ClaimedOrder, result: TryResult): Unit = TODO("$claimed $result")
}
