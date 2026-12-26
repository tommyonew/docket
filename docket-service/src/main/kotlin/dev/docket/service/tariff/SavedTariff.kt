package dev.docket.service.tariff

import kotlinx.serialization.Serializable

/** One file as tools/record-tariff.sh writes it. The names and the values are still those of the tariff. */
@Serializable
internal class SavedTariff(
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
internal class SavedSource(val url: String, val fetchedOn: String, val sha256: String)

@Serializable
internal class SavedMeasure(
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
internal class SavedAdditionalCode(val code: String, val description: String)

/** One part of a duty. Without [money] and [unit] the amount is a percentage. */
@Serializable
internal class SavedComponent(
    val expression: String,
    val amount: String?,
    val money: String?,
    val unit: String?,
    val qualifier: String?,
)

@Serializable
internal class SavedCondition(val code: String, val action: String, val document: String?, val amount: String?)
