package dev.docket.service.store

import dev.docket.domain.duty.Reason
import dev.docket.domain.tariff.DocumentCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One reason. Its field `type` has the name in [SerialName]. */
@Serializable
internal sealed interface ReasonJson {
    @Serializable
    @SerialName("CODE_NOT_FOUND")
    data class CodeNotFound(val line: Int) : ReasonJson

    @Serializable
    @SerialName("NOT_DECLARABLE")
    data class NotDeclarable(val line: Int) : ReasonJson

    @Serializable
    @SerialName("NO_SINGLE_BASE_DUTY")
    data class NoSingleBaseDuty(val line: Int, val found: Int) : ReasonJson

    @Serializable
    @SerialName("NO_SINGLE_VAT")
    data class NoSingleVat(val line: Int, val found: Int) : ReasonJson

    @Serializable
    @SerialName("DUTY_NOT_IN_PERCENT")
    data class DutyNotInPercent(val line: Int, val text: String) : ReasonJson

    @Serializable
    @SerialName("DOCUMENT_MISSING")
    data class DocumentMissing(val line: Int, val measure: String, val oneOf: List<String>) : ReasonJson

    @Serializable
    @SerialName("AMOUNT_TOO_LARGE")
    data class AmountTooLarge(val line: Int?, val label: String) : ReasonJson

    @Serializable
    @SerialName("UNKNOWN_MEASURE")
    data class UnknownMeasure(val line: Int, val typeId: String, val description: String) : ReasonJson
}

internal fun Reason.toJson(): ReasonJson = when (this) {
    is Reason.CodeNotFound -> ReasonJson.CodeNotFound(line)
    is Reason.NotDeclarable -> ReasonJson.NotDeclarable(line)
    is Reason.NoSingleBaseDuty -> ReasonJson.NoSingleBaseDuty(line, found)
    is Reason.NoSingleVat -> ReasonJson.NoSingleVat(line, found)
    is Reason.DutyNotInPercent -> ReasonJson.DutyNotInPercent(line, text)
    is Reason.DocumentMissing -> ReasonJson.DocumentMissing(line, measure, oneOf.map { it.text })
    is Reason.AmountTooLarge -> ReasonJson.AmountTooLarge(line, label)
    is Reason.UnknownMeasure -> ReasonJson.UnknownMeasure(line, typeId, description)
}

internal fun ReasonJson.toReason(): Reason = when (this) {
    is ReasonJson.CodeNotFound -> Reason.CodeNotFound(line)
    is ReasonJson.NotDeclarable -> Reason.NotDeclarable(line)
    is ReasonJson.NoSingleBaseDuty -> Reason.NoSingleBaseDuty(line, found)
    is ReasonJson.NoSingleVat -> Reason.NoSingleVat(line, found)
    is ReasonJson.DutyNotInPercent -> Reason.DutyNotInPercent(line, text)
    is ReasonJson.DocumentMissing -> Reason.DocumentMissing(line, measure, oneOf.map(::DocumentCode).toSet())
    is ReasonJson.AmountTooLarge -> Reason.AmountTooLarge(line, label)
    is ReasonJson.UnknownMeasure -> Reason.UnknownMeasure(line, typeId, description)
}
