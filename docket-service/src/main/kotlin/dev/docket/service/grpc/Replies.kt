package dev.docket.service.grpc

import com.google.protobuf.Timestamp
import com.google.protobuf.timestamp
import dev.docket.api.v1.Amounts
import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationReplyKt
import dev.docket.api.v1.Filed
import dev.docket.api.v1.LineDecision
import dev.docket.api.v1.amounts
import dev.docket.api.v1.declarationReply
import dev.docket.api.v1.filed
import dev.docket.api.v1.invoice
import dev.docket.api.v1.invoiceLine
import dev.docket.api.v1.lineDecision
import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.Sent
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.service.explain.oldTariffWarning
import java.time.Instant
import java.time.LocalDate
import dev.docket.api.v1.Invoice as InvoiceMessage

/** Sets the one message of the state, so a caller never sees a value that the state does not have. */
internal fun Declaration.toReply(): DeclarationReply {
    val declaration = this
    return declarationReply {
        declarationId = declaration.id.value
        invoice = declaration.invoice.toMessage()
        declaration.approvals.forEach { (line, approval) -> decisions[line] = approval.toMessage() }
        when (declaration) {
            is Draft -> draft = DeclarationReplyKt.draft {}
            is NeedsBroker -> needsBroker = declaration.toMessage()
            is Ready -> ready = DeclarationReplyKt.ready { amounts = declaration.assessment.toAmounts() }
            is Filing -> filing = DeclarationReplyKt.filing { filed = declaration.toFiled() }
            is Accepted -> accepted = declaration.toMessage()
            is Released -> released = declaration.toMessage()
            is Refused -> refused = declaration.toMessage()
        }
    }
}

private fun NeedsBroker.toMessage(): DeclarationReply.NeedsBroker {
    val all = reasons.map { it.toMessage() }
    return DeclarationReplyKt.needsBroker { reasons += all }
}

private fun Accepted.toMessage(): DeclarationReply.Accepted {
    val from = this
    return DeclarationReplyKt.accepted {
        filed = from.toFiled()
        mrn = from.mrn.text
        acceptedAt = from.acceptedAt.toMessage()
    }
}

private fun Released.toMessage(): DeclarationReply.Released {
    val from = this
    return DeclarationReplyKt.released {
        filed = from.toFiled()
        mrn = from.mrn.text
        acceptedAt = from.acceptedAt.toMessage()
        releasedAt = from.releasedAt.toMessage()
    }
}

private fun Refused.toMessage(): DeclarationReply.Refused {
    val from = this
    return DeclarationReplyKt.refused {
        filed = from.toFiled()
        problems += from.problems
    }
}

private fun Sent.toFiled(): Filed {
    val from = this
    return filed {
        lrn = from.lrn.text
        filedAt = from.filedAt.toMessage()
        amounts = from.assessment.toAmounts()
    }
}

internal fun Assessment.toAmounts(): Amounts {
    val from = this
    return amounts {
        dutyPence = from.duty.value
        vatPence = from.vat.value
        totalPence = from.total.value
        assessedOn = from.on.toString()
        from.dayOfOldTariff()?.let { tariffWarning = oldTariffWarning(it) }
    }
}

/** The day of the oldest tariff file, when that was before the day of the assessment. */
private fun Assessment.dayOfOldTariff(): LocalDate? = lines.minOf { it.source.fetchedOn }.takeIf { it < on }

private fun Approval.toMessage(): LineDecision {
    val from = this
    return lineDecision {
        code = from.code.digits
        documents += from.documents.map { it.text }.sorted()
        approvedBy = from.approvedBy
    }
}

private fun Invoice.toMessage(): InvoiceMessage {
    val from = this
    return invoice {
        reference = from.reference
        lines += from.lines.map { line ->
            invoiceLine {
                number = line.number
                description = line.description
                valuePence = line.value.value
                origin = line.origin.country
            }
        }
        transportToBorderPence = from.transportToBorder.value
        costsAfterBorderPence = from.costsAfterBorder.value
    }
}

internal fun Instant.toMessage(): Timestamp {
    val from = this
    return timestamp {
        seconds = from.epochSecond
        nanos = from.nano
    }
}
