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
import dev.docket.service.store.Person
import dev.docket.service.store.RequestId
import dev.docket.api.v1.Invoice as InvoiceMessage
import dev.docket.api.v1.InvoiceLine as LineMessage

internal class Creation(val requestId: RequestId, val invoice: Invoice, val by: Actor)

internal class ApprovalWish(val id: DeclarationId, val line: Int, val approval: Approval)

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
    return Creation(RequestId(requestId), invoice.toInvoice(), Person(createdBy))
}

internal fun ApproveLineRequest.toWish(): ApprovalWish {
    require(hasDeclarationId()) { missing("declaration_id") }
    require(hasLine()) { missing("line") }
    require(hasDecision()) { missing("decision") }
    val documents = decision.documentsList.map(::DocumentCode).toSet()
    val approval = Approval(CommodityCode(decision.code), documents, decision.approvedBy)
    return ApprovalWish(DeclarationId(declarationId), line, approval)
}

internal fun FileDeclarationRequest.toWish(): FilingWish {
    require(hasDeclarationId()) { missing("declaration_id") }
    require(hasConfirmedTotalPence()) { missing("confirmed_total_pence") }
    val total = named("confirmed_total_pence") { Pence(confirmedTotalPence) }
    return FilingWish(DeclarationId(declarationId), total, Person(filedBy))
}

internal fun GetDeclarationRequest.toId(): DeclarationId {
    require(hasDeclarationId()) { missing("declaration_id") }
    return DeclarationId(declarationId)
}

private fun InvoiceMessage.toInvoice(): Invoice {
    require(hasTransportToBorderPence()) { missing("transport_to_border_pence") }
    require(hasCostsAfterBorderPence()) { missing("costs_after_border_pence") }
    val read = linesList.mapIndexed { index, line -> line.toLine(place = index + 1) }
    val transport = named("transport_to_border_pence") { Pence(transportToBorderPence) }
    val costs = named("costs_after_border_pence") { Pence(costsAfterBorderPence) }
    return Invoice(reference, read, transport, costs)
}

/** [place] finds a line that does not say its number. */
private fun LineMessage.toLine(place: Int): InvoiceLine {
    require(hasNumber()) { missing("number of the $place. line") }
    require(hasValuePence()) { missing("value_pence of line $number") }
    val value = named("value_pence of line $number") { Pence(valuePence) }
    val from = named("origin of line $number") { Origin(origin) }
    return InvoiceLine(number, description, value, from)
}

/** The rule of an amount or an origin does not know in which field the value was, so its error gets the name here. */
private inline fun <T> named(field: String, read: () -> T): T = try {
    read()
} catch (broken: IllegalArgumentException) {
    throw IllegalArgumentException("$field: ${broken.message}", broken)
}

/** Trap T6: without this check a missing number would read as 0. */
private fun missing(field: String): String = "$field is missing"
