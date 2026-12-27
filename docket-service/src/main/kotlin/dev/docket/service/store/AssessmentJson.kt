package dev.docket.service.store

import dev.docket.domain.duty.Assessment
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

internal fun Assessment.toJson(): AssessmentJson = TODO()

internal fun AssessmentJson.toAssessment(): Assessment = TODO()
