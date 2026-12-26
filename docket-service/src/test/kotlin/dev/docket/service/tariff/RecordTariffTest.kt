package dev.docket.service.tariff

import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.Measure
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val ADDRESS = "https://www.trade-tariff.service.gov.uk/api/v2/commodities/$CODE"

/** It copies the invented answer to the file that the script asks for, when the script asks for the right address. */
private const val CURL = """#!/bin/bash
while [[ "${'$'}1" != --output ]]; do shift; done
cp "${'$'}ANSWER" "${'$'}2" && [[ "${'$'}3" == "$ADDRESS" ]]
"""

private const val DATE = """#!/bin/bash
[[ "${'$'}*" == "-u +%F" ]] && echo 2026-12-26
"""

/** Runs tools/record-tariff.sh in a folder of its own, with a curl and a date of its own. */
class RecordTariffTest {
    @TempDir
    private lateinit var folder: Path

    private val saved get() = folder.resolve("tariff/$CODE.json")
    private val sources get() = folder.resolve("tariff/SOURCES.md")
    private val good = resource("answer.json")

    private fun resource(name: String) = checkNotNull(javaClass.getResource("/record/$name")).readText()

    @BeforeEach
    fun `an older recording is there`() {
        folder.resolve("tariff").createDirectories()
        saved.writeText("the old file")
        sources.writeText("the old sources")
    }

    private fun record(answer: String): Int {
        val tools = Path.of(System.getProperty("docket.root"), "tools")
        listOf("record-tariff.sh", "keep.jq").forEach { name ->
            tools.resolve(name).copyTo(folder.resolve("tools").createDirectories().resolve(name), overwrite = true)
        }
        val programs = folder.resolve("bin").createDirectories()
        mapOf("curl" to CURL, "date" to DATE).forEach { (name, text) ->
            programs.resolve(name).apply { writeText(text) }.toFile().setExecutable(true)
        }
        val process = ProcessBuilder("/bin/bash", folder.resolve("tools/record-tariff.sh").toString(), CODE)
        process.environment()["PATH"] = "$programs:${System.getenv("PATH")}"
        process.environment()["ANSWER"] = folder.resolve("answer.json").apply { writeText(answer) }.toString()
        return process.redirectErrorStream(true).redirectOutput(folder.resolve("log").toFile()).start().waitFor()
    }

    private fun nothingChanged() {
        saved.readText() shouldBe "the old file"
        sources.readText() shouldBe "the old sources"
    }

    @Test
    fun `a good answer becomes a file with every value, and a row in the sources`() {
        record(good) shouldBe 0
        val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(good.toByteArray()))
        val expected = resource("saved.json").replace("HASH OF THE ANSWER", hash)
        Json.parseToJsonElement(saved.readText()) shouldBe Json.parseToJsonElement(expected)
        sources.readText() shouldContain "| $CODE | invented \\| tubes | <$ADDRESS> | 2026-12-26 | `$hash` |"
    }

    @Test
    fun `the sources keep the rows of the other files`() {
        val source = """{"url":"invented","fetchedOn":"2026-12-24","sha256":"abc"}"""
        val other = """{"code":"1111111111","description":"x","source":$source}"""
        folder.resolve("tariff/1111111111.json").writeText(other)
        record(good) shouldBe 0
        sources.readText().lines().filter { it.startsWith("| 1") }.map { it.take(12) } shouldBe
            listOf("| 1111111111", "| $CODE")
    }

    @Test
    fun `an empty answer is named`() {
        record("") shouldNotBe 0
        folder.resolve("log").readText() shouldContain "the answer is empty"
    }

    @Test
    fun `the reader understands what the script writes`() {
        record(good) shouldBe 0
        val (duty, control) = TariffReader(saved.parent).find(CommodityCode(CODE)).shouldNotBeNull().measures
        duty.shouldBeInstanceOf<Measure.Unknown>().why shouldContain "2500"
        control.shouldBeInstanceOf<Measure.Control>().groups.single().code shouldBe "C"
    }

    @Test
    fun `an answer that is not complete changes nothing`() {
        val wrong = mapOf(
            "empty" to "",
            "about another code" to good.replace("\"$CODE\"", "\"1234567891\""),
            "an area without a country" to good.replace("""[{"id": "US"}, {"id": "FR"}, {"id": "NO"}]""", "[]"),
            "no unit in a duty" to good.replace(""""measurement_unit_code": "DTN",""", ""),
            "no amount in a condition" to good.replace(""", "condition_duty_amount": 5.5""", ""),
            "no text of a duty" to good.replace(""""base": """"", ""),
            "a type without a series" to good.replace("""series_id": "B"""", """series_id": null"""),
            "a day with another time" to good.replace("T23:59:59.000Z", "T12:00:00.000Z"),
            "an additional code without its data" to good.replace(""""data": {"id": "a"}""", """"other": 1"""),
            "a condition that is not there" to good.replace(""""id": "c3",""", """"id": "c4","""),
            "no word on whether it is declarable" to good.replace(""""declarable": true""", """"declarable": null"""),
            "a heading that says it is declarable" to good.replace(""""type": "commodity"""", """"type": "heading""""),
            "a code that ends" to good.replace("""validity_end_date": null""", """validity_end_date": "2027-01-31""""),
        )
        wrong.forEach { (what, answer) ->
            withClue(what) {
                answer shouldNotBe good
                record(answer) shouldNotBe 0
                nothingChanged()
            }
        }
    }

    @Test
    fun `another file that is empty or cannot be read stops the recording before anything changes`() {
        val other = folder.resolve("tariff/1111111111.json").apply { writeText("") }
        record(good) shouldNotBe 0
        nothingChanged()
        other.writeText("""{"code":"1111111111"}""")
        other.toFile().setReadable(false)
        record(good) shouldNotBe 0
        nothingChanged()
    }
}
