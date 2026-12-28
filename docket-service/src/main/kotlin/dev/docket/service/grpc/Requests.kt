package dev.docket.service.grpc

import dev.docket.api.v1.ApproveLineRequest
import dev.docket.api.v1.CreateDeclarationRequest
import dev.docket.api.v1.FileDeclarationRequest
import dev.docket.api.v1.GetDeclarationRequest
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin
import dev.docket.service.store.Actor
import dev.docket.service.store.RequestId
import dev.docket.api.v1.Invoice as InvoiceMessage
import dev.docket.api.v1.InvoiceLine as LineMessage

internal class Creation(val requestId: RequestId, val invoice: Invoice, val by: Actor)

internal class Decision(val id: DeclarationId, val line: Int, val approval: Approval)

internal class FilingWish(val id: DeclarationId, val confirmedTotal: Pence, val by: Actor)

/**
 * A value that breaks a rule is the mistake of the caller. Only what is made from the request belongs in [read]:
 * the same exception from the store means a broken program.
 */
internal inline fun <T> fromRequest(read: () -> T): T = try {
    read()
} catch (broken: IllegalArgumentException) {
    throw invalid(broken.message ?: "a value of the request is wrong")
}

internal fun CreateDeclarationRequest.toCreation(): Creation {
    require(hasInvoice()) { missing("invoice") }
    return Creation(RequestId(requestId), invoice.toInvoice(), Actor(createdBy))
}

internal fun ApproveLineRequest.toDecision(): Decision {
    require(hasDeclarationId()) { missing("declaration_id") }
    require(hasLine()) { missing("line") }
    require(hasDecision()) { missing("decision") }
    val documents = decision.documentsList.map(::DocumentCode).toSet()
    val approval = Approval(CommodityCode(decision.code), documents, decision.approvedBy)
    return Decision(DeclarationId(declarationId), line, approval)
}

internal fun FileDeclarationRequest.toWish(): FilingWish {
    require(hasDeclarationId()) { missing("declaration_id") }
    require(hasConfirmedTotalPence()) { missing("confirmed_total_pence") }
    return FilingWish(DeclarationId(declarationId), Pence(confirmedTotalPence), Actor(filedBy))
}

internal fun GetDeclarationRequest.toId(): DeclarationId {
    require(hasDeclarationId()) { missing("declaration_id") }
    return DeclarationId(declarationId)
}

private fun InvoiceMessage.toInvoice(): Invoice {
    require(hasTransportToBorderPence()) { missing("transport_to_border_pence") }
    require(hasCostsAfterBorderPence()) { missing("costs_after_border_pence") }
    val read = linesList.mapIndexed { index, line -> line.toLine(place = index + 1) }
    return Invoice(reference, read, Pence(transportToBorderPence), Pence(costsAfterBorderPence))
}

/** [place] finds a line that does not say its number. */
private fun LineMessage.toLine(place: Int): InvoiceLine {
    require(hasNumber()) { missing("number of the $place. line") }
    require(hasValuePence()) { missing("value_pence of line $number") }
    return InvoiceLine(number, description, Pence(valuePence), Origin(origin))
}

/** Trap T6: without this check a missing number would read as 0. */
private fun missing(field: String): String = "$field is missing"
