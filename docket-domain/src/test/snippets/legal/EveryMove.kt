package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.tariff.Tariff
import java.time.Instant
import java.time.LocalDate

/** The same moves as in the wrong snippets, each from the state that has it. */
fun fromDraftToRelease(invoice: Invoice, approval: Approval, tariff: Tariff, on: LocalDate, at: Instant): String {
    val draft: Draft = newDraft(DeclarationId(1), invoice)
    return when (val open = draft.approve(1, approval, tariff, on)) {
        is Draft, is NeedsBroker -> wordFor(open.approve(1, approval, tariff, on))
        is Ready -> afterFiling(open.file(at), at).joinToString { wordFor(it) }
    }
}

/** The office decides one or the other, so both start from the same declaration here. */
fun afterFiling(filing: Filing, at: Instant): List<Declaration> {
    val accepted: Accepted = filing.accept(Mrn("26GB00000000000009"), at)
    val released: Released = accepted.release(at)
    val refused: Refused = filing.refuse(listOf("Line 1 has no weight."))
    return listOf(released, refused)
}

fun wordFor(declaration: Declaration): String = when (declaration) {
    is Draft -> "no code"
    is NeedsBroker -> "${declaration.reasons.size} reasons"
    is Ready -> "pence ${declaration.assessment.total.value}"
    is Filing -> declaration.lrn.text
    is Accepted -> declaration.mrn.text
    is Released -> "since ${declaration.releasedAt}"
    is Refused -> declaration.problems.joinToString()
}
