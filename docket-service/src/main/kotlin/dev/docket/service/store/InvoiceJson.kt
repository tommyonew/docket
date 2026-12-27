package dev.docket.service.store

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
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

internal fun Invoice.toJson(): InvoiceJson = TODO()

internal fun InvoiceJson.toInvoice(): Invoice = TODO()

internal fun Approval.toJson(): ApprovalJson = TODO()

internal fun ApprovalJson.toApproval(): Approval = TODO()
