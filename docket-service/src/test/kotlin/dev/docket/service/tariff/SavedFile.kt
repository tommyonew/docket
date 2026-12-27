package dev.docket.service.tariff

import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.TariffEntry
import io.kotest.matchers.nulls.shouldNotBeNull
import java.nio.file.Path
import kotlin.io.path.writeText

/** Short ways to write an invented tariff file, in the form of tools/record-tariff.sh. */
internal const val CODE = "1234567890"

internal fun percent(amount: String) = component(amount = amount)

internal fun component(
    expression: String = "01",
    amount: String = "6.0",
    money: String? = null,
    unit: String? = null,
    qualifier: String? = null,
) = """{"expression":"$expression","amount":"$amount","money":${json(money)},"unit":${json(unit)},
    "qualifier":${json(qualifier)}}"""

internal fun condition(code: String, action: String, document: String? = null, amount: String? = null) =
    """{"code":"$code","action":"$action","document":${json(document)},"amount":${json(amount)}}"""

/** One measure of the file. Its text is the JSON. */
internal data class Invented(
    val typeId: String,
    val series: String = "C",
    val area: String = "US",
    val excluded: List<String> = emptyList(),
    val additionalCode: String? = null,
    val duty: String = "6.00 %",
    val components: List<String> = listOf(percent("6.0")),
    val conditions: List<String> = emptyList(),
) {
    private val additional = additionalCode?.let { """{"code":"$it","description":"text of $it"}""" }

    override fun toString() = """{"id":1,"typeId":"$typeId","series":"$series","description":"measure $typeId",
        "area":"$area","excluded":[${excluded.joinToString { json(it) }}],"from":"2021-02-03","until":"2026-12-31",
        "additionalCode":$additional,"duty":"$duty","components":$components,"conditions":$conditions}"""
}

internal fun control(vararg conditions: String, additionalCode: String? = null) = Invented(
    "724",
    series = "B",
    additionalCode = additionalCode,
    duty = "",
    components = emptyList(),
    conditions = conditions.toList(),
)

/** Writes the file and reads it again. The area 1011 has the members NO and US, and 1500 has none. */
internal fun Path.entryWith(
    vararg measures: String,
    code: String = CODE,
    type: String = "commodity",
    declarable: Boolean = true,
): TariffEntry {
    resolve("$CODE.json").writeText(
        """{"source":{"url":"invented/$CODE","fetchedOn":"2026-12-24","sha256":"abc"},"code":"$code","type":"$type",
        "declarable":$declarable,"description":"invented goods","areas":{"1011":["NO","US"],"1013":["NO"],"1500":[]},
        "measures":${measures.toList()}}""",
    )
    return TariffReader(this).find(CommodityCode(CODE)).shouldNotBeNull()
}

internal fun Path.read(measure: Invented): Measure = entryWith(measure.toString()).measures.single()

private fun json(text: String?) = if (text == null) "null" else "\"$text\""
