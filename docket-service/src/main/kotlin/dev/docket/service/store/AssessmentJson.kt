package dev.docket.service.store

import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Step
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.TariffSource
import dev.docket.service.tariff.day
import kotlinx.serialization.Serializable

/** The sums of all lines are not in it, because the domain works them out again. */
@Serializable
internal data class AssessmentJson(val on: String, val lines: List<LineAssessmentJson>)

@Serializable
internal data class LineAssessmentJson(
    val line: Int,
    val code: String,
    val customsValuePence: Long,
    val dutyPence: Long,
    val vatValuePence: Long,
    val vatPence: Long,
    val steps: List<StepJson>,
    val reliefsNotClaimed: List<String>,
    val source: SourceJson,
)

@Serializable
internal data class StepJson(val label: String, val amountPence: Long, val because: String)

@Serializable
internal data class SourceJson(val url: String, val fetchedOn: String, val sha256: String)

internal fun Assessment.toJson() = AssessmentJson(on.toString(), lines.map { it.toJson() })

internal fun AssessmentJson.toAssessment() = Assessment(day(on), lines.map { it.toLineAssessment() })

private fun LineAssessment.toJson() = LineAssessmentJson(
    line = line,
    code = code.digits,
    customsValuePence = customsValue.value,
    dutyPence = duty.value,
    vatValuePence = vatValue.value,
    vatPence = vat.value,
    steps = steps.map { StepJson(it.label, it.amount.value, it.because) },
    reliefsNotClaimed = reliefsNotClaimed,
    source = SourceJson(source.url, source.fetchedOn.toString(), source.sha256),
)

private fun LineAssessmentJson.toLineAssessment() = LineAssessment(
    line = line,
    code = CommodityCode(code),
    customsValue = Pence(customsValuePence),
    duty = Pence(dutyPence),
    vatValue = Pence(vatValuePence),
    vat = Pence(vatPence),
    steps = steps.map { Step(it.label, Pence(it.amountPence), it.because) },
    reliefsNotClaimed = reliefsNotClaimed,
    source = TariffSource(source.url, day(source.fetchedOn), source.sha256),
)
