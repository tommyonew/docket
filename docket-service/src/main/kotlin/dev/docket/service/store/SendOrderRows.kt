package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.filing.SendOrder
import dev.docket.service.office.StoredMessage
import dev.docket.service.office.toMessage
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

private const val INSERT = """
INSERT INTO send_order (lrn, body, status, attempts, next_try_at)
VALUES (:lrn, :body, 'WAITING', 0, :nextTryAt)
"""

private const val SELECT_DUE = """
SELECT d.id, o.body, o.first_sent_at, o.attempts
FROM send_order o JOIN declaration d ON d.lrn = o.lrn
WHERE o.status = 'WAITING' AND o.next_try_at <= :now AND (o.leased_until IS NULL OR o.leased_until <= :now)
ORDER BY o.next_try_at, o.lrn
LIMIT :limit
FOR UPDATE OF o SKIP LOCKED
"""

private const val LEASE = """
UPDATE send_order
SET leased_until = :leasedUntil, first_sent_at = COALESCE(first_sent_at, :firstSentAt)
WHERE lrn = :lrn
"""

private const val FINISH = """
UPDATE send_order
SET status = :status, attempts = attempts + 1, next_try_at = :nextTryAt, leased_until = NULL, last_problem = :problem
WHERE lrn = :lrn AND status = 'WAITING' AND leased_until = :leasedUntil
"""

private const val SETTLE = """
UPDATE send_order
SET status = 'RECEIVED', leased_until = NULL, last_problem = NULL
WHERE lrn = :lrn AND status <> 'RECEIVED'
"""

private const val SELECT_FOR_PERSON = """
SELECT d.id, o.first_sent_at, o.last_problem
FROM send_order o JOIN declaration d ON d.lrn = o.lrn
WHERE o.status = 'WITH_PERSON'
ORDER BY o.first_sent_at, o.lrn
"""

/** A send order and the stored text that goes to the office. */
internal class DueOrder(val order: SendOrder, val body: StoredMessage)

/** The status names of 4.1. */
internal enum class OrderStatus { WAITING, RECEIVED, WITH_PERSON }

/** The table `send_order`: what the office must still get. */
@Repository
class SendOrderRows(private val jdbc: JdbcClient) {
    /** Due at once. The body is stored here and never made again, so every try sends the same one. */
    fun insert(filing: Filing, at: Instant) {
        jdbc.sql(INSERT)
            .param("lrn", filing.lrn.text)
            .json("body", filing.toMessage())
            .time("nextTryAt", at)
            .update()
    }

    /** Locks the rows until the transaction ends. Rows that somebody else has locked are left out. */
    internal fun lockDue(now: Instant, limit: Int): List<DueOrder> {
        checkTransaction()
        return jdbc.sql(SELECT_DUE).time("now", now).param("limit", limit).query { row, _ ->
            // An LRN is made from the id and never read back from its text.
            val lrn = Lrn(DeclarationId(row.getLong("id")))
            val order = SendOrder(lrn, row.timeOrNull("first_sent_at"), row.getInt("attempts"))
            DueOrder(order, StoredMessage(row.text("body")))
        }.list()
    }

    /** [firstSentAt] counts only while no time is stored. */
    internal fun lease(lrn: Lrn, until: Instant, firstSentAt: Instant?) {
        checkTransaction()
        val changed = jdbc.sql(LEASE)
            .param("lrn", lrn.text)
            .time("leasedUntil", until)
            .time("firstSentAt", firstSentAt)
            .update()
        // Without a stored lease the order would be sent again and again.
        check(changed == 1) { "send order ${lrn.text} is not there, so its declaration has another LRN" }
    }

    internal fun forPerson(): List<OrderForPerson> = jdbc.sql(SELECT_FOR_PERSON).query { row, _ ->
        OrderForPerson(Lrn(DeclarationId(row.getLong("id"))), row.timeOrNull("first_sent_at"), row.text("last_problem"))
    }.list()

    /** The office has the declaration for sure. False when that was known. */
    internal fun settle(lrn: Lrn): Boolean {
        checkTransaction()
        return jdbc.sql(SETTLE).param("lrn", lrn.text).update() == 1
    }

    /** False when the order is done or somebody else has it now. Then nothing is stored. */
    internal fun finish(claimed: ClaimedOrder, status: OrderStatus, nextTryAt: Instant, problem: String?): Boolean =
        jdbc.sql(FINISH)
            .param("lrn", claimed.order.lrn.text)
            .time("leasedUntil", claimed.leasedUntil)
            .param("status", status.name)
            .time("nextTryAt", nextTryAt)
            .param("problem", problem)
            .update() == 1
}
