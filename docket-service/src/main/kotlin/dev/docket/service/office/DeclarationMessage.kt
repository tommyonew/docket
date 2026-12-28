package dev.docket.service.office

import dev.docket.domain.declaration.Filing
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.duty.LineAssessment
import kotlinx.serialization.Serializable

/** What the office gets for one declaration. The names are those of the office. */
@Serializable
internal data class DeclarationMessage(
    val lrn: String,
    val reference: String,
    val dutyPence: Long,
    val vatPence: Long,
    val lines: List<LineMessage>,
)

@Serializable
internal data class LineMessage(
    val line: Int,
    val code: String,
    val origin: String,
    val documents: List<String>,
    val customsValuePence: Long,
    val dutyPence: Long,
    val vatPence: Long,
)

internal fun Filing.toMessage() = DeclarationMessage(
    lrn = lrn.text,
    reference = invoice.reference,
    dutyPence = assessment.duty.value,
    vatPence = assessment.vat.value,
    // A declaration always has the amounts of its own lines, in the same order.
    lines = invoice.lines.zip(assessment.lines) { line, amounts ->
        lineMessage(line, approvals.getValue(line.number), amounts)
    },
)

private fun lineMessage(line: InvoiceLine, approval: Approval, amounts: LineAssessment) = LineMessage(
    line = line.number,
    code = approval.code.digits,
    origin = line.origin.country,
    documents = approval.documents.map { it.text },
    customsValuePence = amounts.customsValue.value,
    dutyPence = amounts.duty.value,
    vatPence = amounts.vat.value,
)
