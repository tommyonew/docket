package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.DeclarationSnapshot
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.State
import dev.docket.domain.declaration.toDeclaration
import dev.docket.domain.declaration.toSnapshot
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import kotlin.jvm.optionals.getOrNull

private const val NEXT_ID = "SELECT nextval('declaration_id_seq')"

private const val INSERT = """
INSERT INTO declaration (id, request_id, state, version, invoice, approvals)
VALUES (:id, :requestId, :state, :version, :invoice, :approvals)
ON CONFLICT (request_id) DO NOTHING
"""

private const val UPDATE = """
UPDATE declaration
SET state = :state, version = version + 1, approvals = :approvals, reasons = :reasons, assessment = :assessment,
    lrn = :lrn, filed_at = :filedAt, mrn = :mrn, accepted_at = :acceptedAt, released_at = :releasedAt,
    problems = :problems
WHERE id = :id AND version = :version
"""

private const val SELECT = """
SELECT id, state, version, invoice, approvals, reasons, assessment, lrn, filed_at, mrn, accepted_at, released_at,
       problems
FROM declaration
"""

private const val SELECT_BY_ID = "$SELECT WHERE id = :id"

private const val SELECT_BY_REQUEST_ID = "$SELECT WHERE request_id = :requestId"

private const val SELECT_UNCLEAR = "$SELECT WHERE state = 'NEEDS_BROKER' ORDER BY id"

private const val LOCK_BY_LRN = "$SELECT WHERE lrn = :lrn FOR UPDATE"

private const val COUNT_MRN = "SELECT count(*) FROM declaration WHERE mrn = :mrn"

private const val INSERT_HISTORY = """
INSERT INTO history (declaration_id, version, state, actor, at)
VALUES (:id, :version, :state, :actor, :at)
"""

/** A declaration and the version that was read. A change is only stored while the row still has this version. */
data class Stored(val declaration: Declaration, val version: Int)

/** The tables `declaration` and `history`. Every change of a declaration writes its history row too. */
@Repository
class DeclarationRows(private val jdbc: JdbcClient) {
    fun nextId(): DeclarationId = DeclarationId(jdbc.sql(NEXT_ID).query(Long::class.java).single())

    /** False when the request id is taken. Then nothing is stored. */
    fun insert(draft: Draft, requestId: RequestId, by: Actor, at: Instant): Boolean {
        checkTransaction()
        val row = draft.toSnapshot()
        val inserted = jdbc.sql(INSERT)
            .param("id", row.id.value)
            .param("requestId", requestId.text)
            .param("state", row.state.name)
            .param("version", 1)
            .json("invoice", row.invoice.toJson())
            .json("approvals", row.approvalsJson())
            .update()
        if (inserted == 0) return false
        insertHistory(row, 1, by, at)
        return true
    }

    fun find(id: DeclarationId): Stored? = jdbc.sql(SELECT_BY_ID).param("id", id.value).stored()

    fun find(requestId: RequestId): Stored? = jdbc.sql(SELECT_BY_REQUEST_ID).param("requestId", requestId.text).stored()

    /** The oldest first. */
    internal fun unclear(): List<NeedsBroker> =
        jdbc.sql(SELECT_UNCLEAR).query { row, _ -> row.readDeclaration() }.list().filterIsInstance<NeedsBroker>()

    /** Nobody else changes it until the transaction ends. [lrn] is a text of the office, so it can be anything. */
    internal fun lock(lrn: String): Stored? {
        checkTransaction()
        return jdbc.sql(LOCK_BY_LRN).param("lrn", lrn).stored()
    }

    internal fun isTaken(mrn: Mrn): Boolean =
        jdbc.sql(COUNT_MRN).param("mrn", mrn.text).query(Int::class.java).single() > 0

    /** False when someone else has changed the row since it was [seen]. Then nothing is stored. */
    fun update(seen: Stored, next: Declaration, by: Actor, at: Instant): Boolean {
        checkTransaction()
        check(next.id == seen.declaration.id) { "declaration ${seen.declaration.id.value} cannot become another one" }
        val row = next.toSnapshot()
        val updated = jdbc.sql(UPDATE)
            .param("id", row.id.value)
            .param("version", seen.version)
            .param("state", row.state.name)
            .json("approvals", row.approvalsJson())
            .json("reasons", row.reasons?.map { it.toJson() })
            .json("assessment", row.assessment?.toJson())
            .param("lrn", row.lrn)
            .time("filedAt", row.filedAt)
            .param("mrn", row.mrn?.text)
            .time("acceptedAt", row.acceptedAt)
            .time("releasedAt", row.releasedAt)
            .json("problems", row.problems)
            .update()
        if (updated == 0) return false
        insertHistory(row, seen.version + 1, by, at)
        return true
    }

    private fun insertHistory(row: DeclarationSnapshot, version: Int, by: Actor, at: Instant) {
        jdbc.sql(INSERT_HISTORY)
            .param("id", row.id.value)
            .param("version", version)
            .param("state", row.state.name)
            .param("actor", by.name)
            .time("at", at)
            .update()
    }

    private fun JdbcClient.StatementSpec.stored(): Stored? =
        query { row, _ -> Stored(row.readDeclaration(), row.getInt("version")) }.optional().getOrNull()
}

private fun DeclarationSnapshot.approvalsJson() = approvals.mapValues { it.value.toJson() }

private fun ResultSet.readDeclaration(): Declaration = DeclarationSnapshot(
    id = DeclarationId(getLong("id")),
    state = read("state") { State.valueOf(text(it)) },
    invoice = read("invoice") { json<InvoiceJson>(it).toInvoice() },
    approvals = read("approvals") { json<Map<Int, ApprovalJson>>(it).mapValues { (_, stored) -> stored.toApproval() } },
    reasons = read("reasons") { jsonOrNull<List<ReasonJson>>(it)?.map(ReasonJson::toReason) },
    assessment = read("assessment") { jsonOrNull<AssessmentJson>(it)?.toAssessment() },
    lrn = textOrNull("lrn"),
    filedAt = timeOrNull("filed_at"),
    mrn = read("mrn") { textOrNull(it)?.let(::Mrn) },
    acceptedAt = timeOrNull("accepted_at"),
    releasedAt = timeOrNull("released_at"),
    problems = read("problems") { jsonOrNull<List<String>>(it) },
).toDeclaration()

/**
 * A wrong value in a row is not a wrong input of the caller, so it must not look like one. The first error is left out
 * on purpose: it can quote the value, and no product text and no name may get into the log.
 */
private fun <T> ResultSet.read(column: String, value: (String) -> T): T = try {
    value(column)
} catch (_: IllegalArgumentException) {
    error("the column $column of declaration ${getLong("id")} cannot be read")
}
