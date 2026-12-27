package dev.docket.service.tariff

import kotlinx.serialization.Serializable

/** One file as tools/record-tariff.sh writes it. The names and the values are still those of the tariff. */
@Serializable
internal data class SavedTariff(
    val source: SavedSource,
    val code: String,
    val type: String,
    val declarable: Boolean,
    val description: String,
    /** The countries of every area that is not a single country. */
    val areas: Map<String, List<String>>,
    val measures: List<SavedMeasure>,
)

@Serializable
internal data class SavedSource(val url: String, val fetchedOn: String, val sha256: String)

@Serializable
internal data class SavedMeasure(
    val id: Long,
    val typeId: String,
    val series: String,
    val description: String,
    val area: String,
    val excluded: List<String>,
    val from: String,
    val until: String?,
    val additionalCode: SavedAdditionalCode?,
    val duty: String,
    val components: List<SavedComponent>,
    val conditions: List<SavedCondition>,
)

@Serializable
internal data class SavedAdditionalCode(val code: String, val description: String)

/** One part of a duty, for example 6.0 percent or 92.00 pounds for each 100 kg. */
@Serializable
internal data class SavedComponent(
    val expression: String,
    val amount: String?,
    val money: String?,
    val unit: String?,
    val qualifier: String?,
)

@Serializable
internal data class SavedCondition(val code: String, val action: String, val document: String?, val amount: String?)
