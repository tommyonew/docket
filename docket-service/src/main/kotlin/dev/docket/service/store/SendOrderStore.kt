package dev.docket.service.store

import dev.docket.domain.filing.NextStep
import dev.docket.domain.filing.OfficeSays
import dev.docket.domain.filing.SendOrder
import dev.docket.domain.filing.nextStep
import dev.docket.domain.filing.waitAfter
import dev.docket.service.office.StoredMessage
import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock
import java.time.Duration
import java.time.Instant

private const val NOT_STORED =
    "send order {} belongs to nobody or to another worker now, so this result is not stored"

private val log = LoggerFactory.getLogger(SendOrderStore::class.java)

/**
 * A send order that one worker has until [leasedUntil]. [step] is what the worker does first, and [body] is what the
 * office gets, exactly as it was stored.
 */
data class ClaimedOrder(val order: SendOrder, val body: StoredMessage, val step: NextStep, val leasedUntil: Instant)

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
    /** TX-4. An order that was never sent gets the time of its first sending here, so it is stored before the call. */
    fun claim(limit: Int): List<ClaimedOrder> = transactions.execute {
        val now = clock.now()
        val until = now + lease
        sendOrders.lockDue(now, limit).map { due ->
            val step = nextStep(due.order, OfficeSays.NOT_ASKED_YET, now)
            sendOrders.lease(due.order.lrn, until, firstSentAt = now.takeIf { step == NextStep.SEND })
            ClaimedOrder(due.order, due.body, step, until)
        }
    }

    /** TX-5. It changes nothing when the lease has gone to another worker, because that one asks the office itself. */
    fun finish(claimed: ClaimedOrder, result: TryResult) {
        val now = clock.now()
        val isStored = transactions.execute {
            when (result) {
                TryResult.Received -> sendOrders.finish(claimed, OrderStatus.RECEIVED, now, problem = null)

                is TryResult.ForPerson -> sendOrders.finish(claimed, OrderStatus.WITH_PERSON, now, result.why)

                is TryResult.TryLater ->
                    sendOrders.finish(claimed, OrderStatus.WAITING, now + claimed.nextWait, result.problem)
            }
        }
        if (isStored) logResult(claimed, result) else log.warn(NOT_STORED, claimed.order.lrn.text)
    }
}

private val ClaimedOrder.nextWait: Duration get() = waitAfter(order.attempts + 1)

private fun logResult(claimed: ClaimedOrder, result: TryResult) {
    val lrn = claimed.order.lrn.text
    when (result) {
        TryResult.Received -> log.info("send order {} is now RECEIVED", lrn)

        is TryResult.ForPerson -> log.warn("send order {} is now WITH_PERSON: {}", lrn, result.why)

        is TryResult.TryLater ->
            log.warn("send order {} is tried again in {} s: {}", lrn, claimed.nextWait.toSeconds(), result.problem)
    }
}
