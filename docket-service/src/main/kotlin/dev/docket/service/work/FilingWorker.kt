package dev.docket.service.work

import dev.docket.domain.filing.NextStep
import dev.docket.domain.filing.OfficeSays
import dev.docket.domain.filing.nextStep
import dev.docket.service.describe
import dev.docket.service.office.AskResult
import dev.docket.service.office.OfficeClient
import dev.docket.service.office.SendResult
import dev.docket.service.store.ClaimedOrder
import dev.docket.service.store.SendOrderStore
import dev.docket.service.store.TryResult
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.time.Clock

private const val TOO_OLD = "the office has never heard of it, 24 hours or more after the first try"
private const val NOT_READABLE = "the office cannot read the declaration"

private val log = LoggerFactory.getLogger(FilingWorker::class.java)

/**
 * Brings every filed declaration to the office, each one once (SPEC.md 5.3). A try can end anywhere, also with the
 * whole program: the lease runs out, and the next try asks the office first. Several workers can run side by side.
 */
class FilingWorker(
    private val orders: SendOrderStore,
    private val office: OfficeClient,
    private val clock: Clock,
    private val atOnce: Int,
) {
    init {
        require(atOnce > 0) { "a worker that may send $atOnce orders at once would never send any" }
    }

    /** Works until nothing is due. An order that has just failed is not due, so it does not keep this going. */
    suspend fun sendDue() {
        do {
            val claimed = withContext(Dispatchers.IO) { orders.claim(atOnce) }
            // One that fails does not stop the others.
            supervisorScope {
                claimed.forEach { launch(logFailure(it)) { work(it) } }
            }
        } while (claimed.isNotEmpty())
    }

    private suspend fun work(claimed: ClaimedOrder) {
        val result = follow(claimed.step, claimed)
        withContext(Dispatchers.IO) { orders.finish(claimed, result) }
    }

    private suspend fun follow(step: NextStep, claimed: ClaimedOrder): TryResult = when (step) {
        NextStep.SEND -> send(claimed)
        NextStep.ASK_FIRST -> ask(claimed)
        NextStep.GIVE_TO_PERSON -> TryResult.ForPerson(TOO_OLD)
    }

    private suspend fun ask(claimed: ClaimedOrder): TryResult = when (val answer = office.ask(claimed.order.lrn)) {
        AskResult.Found -> TryResult.Received

        is AskResult.Unclear -> TryResult.TryLater(answer.problem)

        AskResult.NeverHeardOfIt ->
            follow(nextStep(claimed.order, OfficeSays.NEVER_HEARD_OF_IT, clock.instant()), claimed)
    }

    private suspend fun send(claimed: ClaimedOrder): TryResult = when (val answer = office.send(claimed.body)) {
        SendResult.Received -> TryResult.Received
        SendResult.NotReadable -> TryResult.ForPerson(NOT_READABLE)
        is SendResult.Unclear -> TryResult.TryLater(answer.problem)
    }
}

/** The order keeps its lease, so nobody takes it before the lease is over. */
private fun logFailure(claimed: ClaimedOrder) = CoroutineExceptionHandler { _, error ->
    log.error("send order {} failed: {}", claimed.order.lrn.text, describe(error))
}
