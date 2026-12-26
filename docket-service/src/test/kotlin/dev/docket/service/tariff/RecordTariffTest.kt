package dev.docket.service.tariff

import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The curl of these tests: it copies the invented answer to the file that the script asks for. */
private const val CURL = """#!/bin/bash
while [[ "${'$'}1" != --output ]]; do shift; done
cp "${'$'}ANSWER" "${'$'}2"
"""

/** Runs tools/record-tariff.sh in a folder of its own, without a network. */
class RecordTariffTest {
    @TempDir
    private lateinit var folder: Path

    private val saved get() = folder.resolve("tariff/$CODE.json")
    private val sources get() = folder.resolve("tariff/SOURCES.md")

    /** One base duty with a condition for the area 1011, in the form of the real answers. */
    private val good = """{
        "data": {"type": "commodity", "relationships": {"import_measures": {"data": [{"id": "7"}]}},
          "attributes": {"goods_nomenclature_item_id": "$CODE", "declarable": true, "description_plain": "tubes"}},
        "included": [
          {"type": "measure", "id": "7",
            "attributes": {"id": 7, "effective_start_date": "2021-01-01T00:00:00.000Z", "effective_end_date": null},
            "relationships": {"measure_type": {"data": {"id": "103"}}, "geographical_area": {"data": {"id": "1011"}},
              "excluded_countries": {"data": []}, "duty_expression": {"data": {"id": "d"}},
              "measure_components": {"data": [{"id": "p"}]}, "measure_conditions": {"data": [{"id": "c"}]}}},
          {"type": "measure_type", "id": "103",
            "attributes": {"measure_type_series_id": "C", "description": "Third country duty"}},
          {"type": "duty_expression", "id": "d", "attributes": {"base": "6.00 %"}},
          {"type": "measure_component", "id": "p", "attributes": {"duty_expression_id": "01", "duty_amount": 6.0,
            "monetary_unit_code": null, "measurement_unit_code": null, "measurement_unit_qualifier_code": null}},
          {"type": "measure_condition", "id": "c", "attributes": {"condition_code": "B", "action_code": "26",
            "document_code": "Y053", "condition_duty_amount": null}},
          {"type": "geographical_area", "id": "1011",
            "relationships": {"children_geographical_areas": {"data": [{"id": "US"}, {"id": "NO"}]}}}
        ]}"""

    private fun record(answer: String): Int {
        val tools = Path.of(System.getProperty("docket.root"), "tools")
        listOf("record-tariff.sh", "keep.jq").forEach { name ->
            tools.resolve(name).copyTo(folder.resolve("tools").createDirectories().resolve(name), overwrite = true)
        }
        val curl = folder.resolve("bin").createDirectories().resolve("curl").apply { writeText(CURL) }
        curl.toFile().setExecutable(true)
        val process = ProcessBuilder("/bin/bash", folder.resolve("tools/record-tariff.sh").toString(), CODE)
        process.environment()["PATH"] = "${curl.parent}:${System.getenv("PATH")}"
        process.environment()["ANSWER"] = folder.resolve("answer.json").apply { writeText(answer) }.toString()
        return process.redirectErrorStream(true).redirectOutput(folder.resolve("log").toFile()).start().waitFor()
    }

    @Test
    fun `a good answer becomes a file and a row in the sources`() {
        record(good.replace("""[{"id": "c"}]""", "[]")) shouldBe 0
        val entry = TariffReader(folder.resolve("tariff")).find(CommodityCode(CODE)).shouldNotBeNull()
        val duty = entry.measures.single().shouldBeInstanceOf<Measure.BaseDuty>()
        duty.duty shouldBe DutyAmount.Percent(Rate(60_000))
        duty.info.area.members.map { it.country } shouldBe listOf("NO", "US")
        sources.readText() shouldContain "| $CODE | tubes |"
        sources.readText() shouldContain entry.source.sha256
    }

    @Test
    fun `an answer that is not complete changes nothing`() {
        folder.resolve("tariff").createDirectories()
        val wrong = mapOf(
            "empty" to "",
            "about another code" to good.replace("\"$CODE\"", "\"1234567891\""),
            "an area without a country" to good.replace("""[{"id": "US"}, {"id": "NO"}]""", "[]"),
            "no unit in a duty" to good.replace(""""measurement_unit_code": null, """, ""),
            "no amount in a condition" to good.replace(""", "condition_duty_amount": null""", ""),
            "no text of the duty" to good.replace(""""base": "6.00 %"""", ""),
            "a heading that says it is declarable" to good.replace(""""type": "commodity"""", """"type": "heading""""),
        )
        wrong.forEach { (what, answer) ->
            withClue(what) {
                answer shouldNotBe good
                saved.writeText("the old file")
                sources.writeText("the old sources")
                record(answer) shouldNotBe 0
                saved.readText() shouldBe "the old file"
                sources.readText() shouldBe "the old sources"
            }
        }
    }

    @Test
    fun `another file that is broken stops the recording before anything changes`() {
        folder.resolve("tariff").createDirectories().resolve("1111111111.json").writeText("")
        saved.writeText("the old file")
        sources.writeText("the old sources")
        record(good) shouldNotBe 0
        saved.readText() shouldBe "the old file"
        sources.readText() shouldBe "the old sources"
    }
}
