package dev.docket.service.store

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin
import kotlinx.serialization.Serializable

/*
 * The JSON in the table `declaration` has types of its own, so that the domain needs no annotations. Stored rows have
 * these names, so whoever renames one here must also change the rows in a migration.
 */

@Serializable
internal data class InvoiceJson(
    val reference: String,
    val lines: List<InvoiceLineJson>,
    val transportToBorderPence: Long,
    val costsAfterBorderPence: Long,
)

@Serializable
internal data class InvoiceLineJson(val line: Int, val description: String, val valuePence: Long, val origin: String)

@Serializable
internal data class ApprovalJson(val code: String, val documents: List<String>, val approvedBy: String)

internal fun Invoice.toJson() = InvoiceJson(
    reference = reference,
    lines = lines.map { InvoiceLineJson(it.number, it.description, it.value.value, it.origin.country) },
    transportToBorderPence = transportToBorder.value,
    costsAfterBorderPence = costsAfterBorder.value,
)

internal fun InvoiceJson.toInvoice() = Invoice(
    reference = reference,
    lines = lines.map { InvoiceLine(it.line, it.description, Pence(it.valuePence), Origin(it.origin)) },
    transportToBorder = Pence(transportToBorderPence),
    costsAfterBorder = Pence(costsAfterBorderPence),
)

internal fun Approval.toJson() = ApprovalJson(code.digits, documents.map { it.text }, approvedBy)

internal fun ApprovalJson.toApproval() =
    Approval(CommodityCode(code), documents.map(::DocumentCode).toSet(), approvedBy)
