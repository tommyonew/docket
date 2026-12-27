package dev.docket.domain.declaration

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.Reason
import java.time.Instant

/** The names that the database uses. */
public enum class State { DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, RELEASED, REFUSED }

/** A declaration as one row of the database, where a state without a value has null. Anybody can make a snapshot. */
public data class DeclarationSnapshot(
    val id: DeclarationId,
    val state: State,
    val invoice: Invoice,
    val approvals: Map<Int, Approval>,
    val reasons: List<Reason>? = null,
    val assessment: Assessment? = null,
    val lrn: String? = null,
    val filedAt: Instant? = null,
    val mrn: Mrn? = null,
    val acceptedAt: Instant? = null,
    val releasedAt: Instant? = null,
    val problems: List<String>? = null,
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

private fun Declaration.row(state: State) = DeclarationSnapshot(id, state, invoice, approvals)

private fun Sent.filedRow(state: State) = row(state).copy(assessment = assessment, lrn = lrn.text, filedAt = filedAt)

/** The only way back from the database. A row that does not fit its state is an error, and never a declaration. */
public fun DeclarationSnapshot.toDeclaration(): Declaration {
    checkLines()
    val declaration = when (state) {
        State.DRAFT -> Draft(id, invoice, approvals)
        State.NEEDS_BROKER -> NeedsBroker(id, invoice, approvals, needed("reasons", reasons?.ifEmpty { null }))
        State.READY -> ready()
        State.FILING -> filing()
        State.ACCEPTED -> accepted()
        State.RELEASED -> accepted().release(needed("releasedAt", releasedAt))
        State.REFUSED -> filing().refuse(needed("problems", problems))
    }
    // What is missing stopped above. What is too much, or another LRN, is not in the declaration and shows here.
    val wrong = namesOfOther(declaration.toSnapshot())
    require(wrong.isEmpty()) { "$here, and this does not fit: ${wrong.joinToString()}" }
    return declaration
}

private val DeclarationSnapshot.here: String get() = "declaration ${id.value} is $state"

private fun <T : Any> DeclarationSnapshot.needed(name: String, value: T?): T =
    requireNotNull(value) { "$here, but it has no $name" }

private fun DeclarationSnapshot.ready() = Ready(id, invoice, approvals, needed("assessment", assessment))

private fun DeclarationSnapshot.filing() = ready().file(needed("filedAt", filedAt))

private fun DeclarationSnapshot.accepted() = filing().accept(needed("mrn", mrn), needed("acceptedAt", acceptedAt))

/** Only a draft can have a line without a code. The amounts must belong to these lines and to these codes. */
private fun DeclarationSnapshot.checkLines() {
    val lines = invoice.lines.map { it.number }
    val isComplete = approvals.keys.containsAll(lines)
    require(lines.containsAll(approvals.keys) && isComplete == (state != State.DRAFT)) {
        "$here, and its approvals do not fit its lines"
    }
    val assessed = assessment?.lines?.map { it.line to it.code } ?: return
    require(assessed == lines.map { it to approvals[it]?.code }) {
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
