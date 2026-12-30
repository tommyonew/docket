package dev.docket.service.store

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Sent
import dev.docket.domain.declaration.toSnapshot
import dev.docket.domain.filing.Decision
import dev.docket.domain.filing.Notice
import dev.docket.domain.filing.decide
import dev.docket.service.office.NewNotice
import dev.docket.service.office.NoticeId
import dev.docket.service.office.readNotice
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock

private val log = LoggerFactory.getLogger(NoticeStore::class.java)

/** What became of a notice. */
sealed interface ApplyResult {
    data class Moved(val declaration: Sent) : ApplyResult

    data object Repeated : ApplyResult

    /** It still waits for an earlier one. */
    data object TooEarly : ApplyResult

    data class Conflict(val why: String) : ApplyResult

    /** Another reader was faster. */
    data object DoneBefore : ApplyResult
}

/** The notices of the office: first they are stored, and then each one is applied on its own. */
@Component
class NoticeStore(
    private val notices: NoticeRows,
    private val declarations: DeclarationRows,
    private val sendOrders: SendOrderRows,
    private val transactions: TransactionOperations,
    private val clock: Clock,
) {
    /** The number of the last notice that is stored. */
    fun cursor(): Long = notices.cursor()

    /** TX-6. Nothing is lost when the program ends after it, because what is stored waits. */
    fun collect(page: List<NewNotice>) {
        val last = page.maxOfOrNull { it.seq } ?: return
        transactions.executeWithoutResult {
            val now = clock.now()
            page.forEach { notices.insert(it, now) }
            notices.moveCursor(last)
        }
    }

    /** Those of one declaration together, in the order in which they came. */
    fun waiting(): List<List<NoticeId>> = notices.waiting().groupBy({ it.lrn }, { it.id }).values.toList()

    /** TX-7 */
    fun apply(id: NoticeId): ApplyResult {
        val applied = transactions.execute {
            val stored = notices.lock(id)
            if (stored.status == NoticeStatus.WAITING) applyWaiting(id, stored) else Applied(ApplyResult.DoneBefore)
        }
        logChanges(id, applied)
        return applied.result
    }

    /** [settled] is the send order that has become `RECEIVED` with this notice. */
    private class Applied(val result: ApplyResult, val settled: Lrn? = null)

    private fun applyWaiting(id: NoticeId, stored: StoredNotice): Applied {
        val seen = declarations.lock(stored.lrn)
        val notice = seen?.let { readNotice(stored.body, Lrn(it.declaration.id)) }
        val result = when {
            seen == null -> ApplyResult.Conflict("nothing was filed with its LRN")
            notice == null -> ApplyResult.Conflict("it cannot be read")
            else -> follow(seen, notice)
        }
        finish(id, result)
        // Also one that is too early or a conflict: the office can only know what it has.
        val isSettled = notice != null && sendOrders.settle(notice.lrn)
        return Applied(result, settled = notice?.lrn.takeIf { isSettled })
    }

    private fun follow(seen: Stored, notice: Notice): ApplyResult =
        when (val decision = decide(seen.declaration, notice)) {
            is Decision.Move -> move(seen, decision.next)
            Decision.Repeated -> ApplyResult.Repeated
            Decision.TooEarly -> ApplyResult.TooEarly
            is Decision.Conflict -> ApplyResult.Conflict(decision.why)
        }

    private fun move(seen: Stored, next: Sent): ApplyResult {
        if (next is Accepted && declarations.isTaken(next.mrn)) {
            return ApplyResult.Conflict("another declaration has the MRN ${next.mrn.text}")
        }
        val isStored = declarations.update(seen, next, Office, clock.now())
        check(isStored) { "declaration ${next.id.value} was changed although it is locked" }
        return ApplyResult.Moved(next)
    }

    private fun finish(id: NoticeId, result: ApplyResult) = when (result) {
        is ApplyResult.Moved -> notices.finish(id, NoticeStatus.APPLIED, why = null)
        ApplyResult.Repeated -> notices.finish(id, NoticeStatus.REPEATED, why = null)
        is ApplyResult.Conflict -> notices.finish(id, NoticeStatus.CONFLICT, result.why)
        ApplyResult.TooEarly, ApplyResult.DoneBefore -> Unit
    }

    private fun logChanges(id: NoticeId, applied: Applied) {
        applied.settled?.let { log.info("send order {} is now RECEIVED because of notice {}", it.text, id.text) }
        when (val result = applied.result) {
            is ApplyResult.Moved -> {
                val moved = result.declaration.toSnapshot()
                log.info("declaration {} is now {} because of notice {}", moved.id.value, moved.state, id.text)
            }

            ApplyResult.Repeated -> log.info("notice {} is now REPEATED", id.text)

            is ApplyResult.Conflict -> log.warn("notice {} is now CONFLICT: {}", id.text, result.why)

            ApplyResult.TooEarly, ApplyResult.DoneBefore -> Unit
        }
    }
}
