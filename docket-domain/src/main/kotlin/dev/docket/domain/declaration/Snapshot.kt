package dev.docket.domain.declaration

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.Reason
import java.time.Instant

/** The names that the database uses. */
public enum class State { DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, RELEASED, REFUSED }

/**
 * A declaration as one row of the database, where a state without a value has null. Anybody can make a snapshot, and
 * must name every value, so that none is forgotten.
 */
public data class DeclarationSnapshot(
    val id: DeclarationId,
    val state: State,
    val invoice: Invoice,
    val approvals: Map<Int, Approval>,
    val reasons: List<Reason>?,
    val assessment: Assessment?,
    val lrn: String?,
    val filedAt: Instant?,
    val mrn: Mrn?,
    val acceptedAt: Instant?,
    val releasedAt: Instant?,
    val problems: List<String>?,
)

public fun Declaration.toSnapshot(): DeclarationSnapshot = when (this) {
    is Draft -> row(State.DRAFT)
    is NeedsBroker -> row(State.NEEDS_BROKER).copy(reasons = reasons)
    is Ready -> row(State.READY).copy(assessment = assessment)
    is Filing -> filedRow(State.FILING)
    is Accepted -> filedRow(State.ACCEPTED).copy(mrn = mrn, acceptedAt = acceptedAt)
    is Released -> filedRow(State.RELEASED).copy(mrn = mrn, acceptedAt = acceptedAt, releasedAt = releasedAt)
    is Refused -> filedRow(State.REFUSED).copy(problems = problems)
}

private fun Declaration.row(state: State) = DeclarationSnapshot(
    id = id,
    state = state,
    invoice = invoice,
    approvals = approvals,
    reasons = null,
    assessment = null,
    lrn = null,
    filedAt = null,
    mrn = null,
    acceptedAt = null,
    releasedAt = null,
    problems = null,
)

private fun Sent.filedRow(state: State) = row(state).copy(assessment = assessment, lrn = lrn.text, filedAt = filedAt)

/** The only way back from the database. A row that does not fit its state is an error, and never a declaration. */
public fun DeclarationSnapshot.toDeclaration(): Declaration {
    checkLines()
    val declaration = when (state) {
        State.DRAFT -> draft()
        State.NEEDS_BROKER -> needsBroker()
        State.READY -> ready()
        State.FILING -> filing()
        State.ACCEPTED -> accepted()
        State.RELEASED -> accepted().release(releasedAt ?: missing("releasedAt"))
        State.REFUSED -> filing().refuse(problems ?: missing("problems"))
    }
    // A value that is too much, or an LRN that is missing or another one, is not in the declaration and shows here.
    val kept = declaration.toSnapshot()
    check(kept == this) { "$here, and this does not fit: ${namesOfOther(kept).joinToString()}" }
    return declaration
}

private val DeclarationSnapshot.here: String get() = "declaration ${id.value} is $state"

private fun DeclarationSnapshot.missing(name: String): Nothing = error("$here, but it has no $name")

private fun DeclarationSnapshot.draft() = Draft(id, invoice.frozen(), approvals.frozen())

private fun DeclarationSnapshot.needsBroker(): NeedsBroker {
    val known = reasons?.ifEmpty { null } ?: missing("reasons")
    return NeedsBroker(id, invoice.frozen(), approvals.frozen(), known.frozenReasons())
}

private fun DeclarationSnapshot.ready(): Ready {
    val amounts = assessment ?: missing("assessment")
    return Ready(id, invoice.frozen(), approvals.frozen(), amounts.frozen())
}

private fun DeclarationSnapshot.filing() = ready().file(filedAt ?: missing("filedAt"))

private fun DeclarationSnapshot.accepted() = filing().accept(mrn ?: missing("mrn"), acceptedAt ?: missing("acceptedAt"))

/** Only a draft can have a line without a code. The amounts must belong to these lines and to these codes. */
private fun DeclarationSnapshot.checkLines() {
    val lines = invoice.lines.map { it.number }
    val isComplete = approvals.keys.containsAll(lines)
    check(lines.containsAll(approvals.keys) && isComplete == (state != State.DRAFT)) {
        "$here, and its approvals do not fit its lines"
    }
    val assessed = assessment?.lines?.map { it.line to it.code } ?: return
    check(assessed == lines.map { it to approvals[it]?.code }) {
        "$here, and its assessment has other lines or codes"
    }
}

private fun DeclarationSnapshot.namesOfOther(row: DeclarationSnapshot): List<String> = listOfNotNull(
    "reasons".takeIf { reasons != row.reasons },
    "assessment".takeIf { assessment != row.assessment },
    "lrn".takeIf { lrn != row.lrn },
    "filedAt".takeIf { filedAt != row.filedAt },
    "mrn".takeIf { mrn != row.mrn },
    "acceptedAt".takeIf { acceptedAt != row.acceptedAt },
    "releasedAt".takeIf { releasedAt != row.releasedAt },
    "problems".takeIf { problems != row.problems },
)
