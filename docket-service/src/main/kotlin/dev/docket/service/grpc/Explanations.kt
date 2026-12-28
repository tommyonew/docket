package dev.docket.service.grpc

import dev.docket.api.v1.ExplainReply
import dev.docket.api.v1.ExplainReplyKt
import dev.docket.api.v1.ExplainedLine
import dev.docket.api.v1.Reason.Kind
import dev.docket.api.v1.explainReply
import dev.docket.api.v1.explainedLine
import dev.docket.api.v1.reason
import dev.docket.api.v1.step
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Sent
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.service.explain.inEnglish
import dev.docket.api.v1.Reason as ReasonMessage

/** The stored assessment as it is. It is not worked out again, so it explains the amounts that a person saw. */
internal fun Declaration.toExplanation(): ExplainReply {
    val declaration = this
    return explainReply {
        declarationId = declaration.id.value
        when (declaration) {
            is Draft -> codesMissing = declaration.toCodesMissing()
            is NeedsBroker -> unclear = declaration.toUnclear()
            is Ready -> explained = declaration.assessment.toExplained()
            is Sent -> explained = declaration.assessment.toExplained()
        }
    }
}

private fun Draft.toCodesMissing(): ExplainReply.CodesMissing {
    val open = invoice.lines.map { it.number } - approvals.keys
    return ExplainReplyKt.codesMissing { lines += open }
}

private fun NeedsBroker.toUnclear(): ExplainReply.Unclear {
    val all = reasons.map { it.toMessage() }
    return ExplainReplyKt.unclear { reasons += all }
}

private fun Assessment.toExplained(): ExplainReply.Explained {
    val from = this
    return ExplainReplyKt.explained {
        amounts = from.toAmounts()
        lines += from.lines.map { it.toMessage() }
    }
}

private fun LineAssessment.toMessage(): ExplainedLine {
    val from = this
    return explainedLine {
        number = from.line
        code = from.code.digits
        steps += from.steps.map {
            step {
                label = it.label
                amountPence = it.amount.value
                because = it.because
            }
        }
        reliefsNotClaimed += from.reliefsNotClaimed
        tariffUrl = from.source.url
        tariffFetchedOn = from.source.fetchedOn.toString()
    }
}

internal fun Reason.toMessage(): ReasonMessage {
    val from = this
    return reason {
        from.line?.let { line = it }
        kind = from.kind()
        text = from.inEnglish()
    }
}

private fun Reason.kind(): Kind = when (this) {
    is Reason.CodeNotFound -> Kind.CODE_NOT_FOUND
    is Reason.NotDeclarable -> Kind.NOT_DECLARABLE
    is Reason.NoSingleBaseDuty -> Kind.NO_SINGLE_BASE_DUTY
    is Reason.NoSingleVat -> Kind.NO_SINGLE_VAT
    is Reason.DutyNotInPercent -> Kind.DUTY_NOT_IN_PERCENT
    is Reason.DocumentMissing -> Kind.DOCUMENT_MISSING
    is Reason.UnknownMeasure -> Kind.UNKNOWN_MEASURE
    is Reason.AmountTooLarge -> Kind.AMOUNT_TOO_LARGE
}
