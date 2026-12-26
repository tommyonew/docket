package dev.docket.service.tariff

import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.Area
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.ConditionGroup
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount.Other
import dev.docket.domain.tariff.DutyAmount.Percent
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.Origin
import dev.docket.domain.tariff.TariffSource
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.LocalDate

private val US = Origin("US")
private val NORWAY = Origin("NO")

/** SPEC.md 3.3, with invented files. The real ones are in [GoldenTariffTest]. */
class TariffReaderTest {
    @TempDir
    private lateinit var folder: Path

    private fun whyUnknown(measure: Invented): String = folder.read(measure).shouldBeInstanceOf<Measure.Unknown>().why

    private fun refusal(block: () -> Unit): String = shouldThrow<IllegalArgumentException>(block).message.orEmpty()

    @Test
    fun `a code without a file is not in the tariff`() {
        TariffReader(folder).find(CommodityCode(CODE)) shouldBe null
    }

    @Test
    fun `a folder that does not exist is refused, or every code would seem unknown`() {
        refusal { TariffReader(folder.resolve("nowhere")) } shouldContain "nowhere"
    }

    @Test
    fun `an entry has the code, the text and the source of its file`() {
        val entry = folder.entryWith()
        entry.code shouldBe CommodityCode(CODE)
        entry.description shouldBe "invented goods"
        entry.source shouldBe TariffSource("invented/$CODE", LocalDate.of(2026, 12, 24), "abc")
        entry.measures shouldBe emptyList()
    }

    @Test
    fun `a file whose code differs from its name is refused`() {
        val message = refusal { folder.entryWith(code = "1234567891") }
        message shouldContain "$CODE.json"
        message shouldContain "1234567891"
    }

    @Test
    fun `a file that is not complete is refused by its name`() {
        refusal { folder.entryWith("""{"id":1}""") } shouldContain "$CODE.json"
    }

    @Test
    fun `only a commodity that says so is declarable`() {
        folder.entryWith().declarable shouldBe true
        folder.entryWith(declarable = false).declarable shouldBe false
        folder.entryWith(type = "heading").declarable shouldBe false
    }

    @Test
    fun `type 103 with one percentage is a base duty in percent`() {
        val duty = folder.read(Invented("103", components = listOf(percent("6.5"))))
            .shouldBeInstanceOf<Measure.BaseDuty>()
        duty.duty shouldBe Percent(Rate(65_000))
        duty.info.id shouldBe 1
        duty.info.description shouldBe "measure 103"
        duty.info.from shouldBe LocalDate.of(2021, 1, 1)
        duty.info.until shouldBe LocalDate.of(2026, 12, 31)
    }

    @Test
    fun `a duty by weight, by piece or of two parts keeps its text`() {
        val text = "92.00 GBP / 100 kg"
        listOf(
            listOf(component(money = "GBP", unit = "DTN")),
            listOf(component(money = "GBP")),
            listOf(component(unit = "NAR")),
            listOf(component(qualifier = "E")),
            listOf(component(expression = "04")),
            listOf(percent("6.0"), component(expression = "04", money = "GBP", unit = "DTN")),
        ).forEach { components ->
            folder.read(Invented("103", duty = text, components = components))
                .shouldBeInstanceOf<Measure.BaseDuty>().duty shouldBe Other(text)
        }
    }

    @Test
    fun `a rate may have four decimals but not five`() {
        folder.read(Invented("103", components = listOf(percent("6.0001"))))
            .shouldBeInstanceOf<Measure.BaseDuty>().duty shouldBe Percent(Rate(60_001))
        refusal { folder.read(Invented("103", components = listOf(percent("6.00001")))) } shouldContain "6.00001"
    }

    @Test
    fun `a base duty with a condition or an additional code is unknown`() {
        whyUnknown(Invented("103", conditions = listOf(condition("B", "27", "C990")))) shouldContain "condition"
        whyUnknown(Invented("103", additionalCode = "2500")) shouldContain "2500"
    }

    @Test
    fun `an area is its members, and a country is its own`() {
        folder.read(Invented("103", area = "1011")).info.area shouldBe Area("1011", setOf(NORWAY, US), emptySet())
        folder.read(Invented("103", area = "US")).info.area shouldBe Area("US", setOf(US), emptySet())
    }

    @Test
    fun `a country or an area can be excluded`() {
        folder.read(Invented("103", area = "1011", excluded = listOf("US"))).info.area.excluded shouldBe setOf(US)
        folder.read(Invented("103", area = "1011", excluded = listOf("1013"))).info.area.excluded shouldBe setOf(NORWAY)
    }

    @Test
    fun `an area that the file does not explain is refused`() {
        refusal { folder.read(Invented("103", area = "9999")) } shouldContain "9999"
        refusal { folder.read(Invented("103", area = "1011", excluded = listOf("9999"))) } shouldContain "9999"
    }

    /** Without its countries the area covers nobody, and a control would be lost in silence. */
    @Test
    fun `an area without a country is refused`() {
        refusal { folder.read(Invented("724", series = "B", area = "1500")) } shouldContain "1500"
        refusal { folder.read(Invented("103", area = "1011", excluded = listOf("1500"))) } shouldContain "1500"
    }

    @Test
    fun `type 305 is VAT, with or without an additional code`() {
        val standard = folder.read(Invented("305", "P", components = listOf(percent("20.0"))))
            .shouldBeInstanceOf<Measure.Vat>()
        standard.rate shouldBe Rate(200_000)
        standard.additionalCode shouldBe null
        standard.info.description shouldBe "measure 305"

        val zero = folder.read(Invented("305", "P", additionalCode = "VATZ", components = listOf(percent("0.0"))))
            .shouldBeInstanceOf<Measure.Vat>()
        zero.rate shouldBe Rate(0)
        zero.additionalCode shouldBe "VATZ"
        zero.info.description shouldBe "text of VATZ"
    }

    @Test
    fun `VAT that is not a percentage or has a condition is unknown`() {
        val byWeight = listOf(component(money = "GBP", unit = "DTN"))
        whyUnknown(Invented("305", "P", duty = "5 GBP", components = byWeight)) shouldContain "5 GBP"
        whyUnknown(Invented("305", "P", conditions = listOf(condition("B", "27", "C990")))) shouldContain "condition"
    }

    @Test
    fun `suspensions, preferences and quotas are reliefs, whatever they ask for`() {
        listOf("117", "119", "142", "143").forEach { typeId ->
            val conditions = listOf(condition("B", "27", "C990"), condition("B", "07"))
            folder.read(Invented(typeId, "C", "US", additionalCode = "2500", conditions = conditions))
                .shouldBeInstanceOf<Measure.Relief>().duty shouldBe Percent(Rate(60_000))
        }
    }

    @Test
    fun `everything else is unknown`() {
        whyUnknown(Invented("552")) shouldBe "no rule for type 552"
        whyUnknown(Invented("122")) shouldBe "no rule for type 122"
        // A document that opens an import control does not make another measure a control.
        val dumping = Invented("552", conditions = listOf(condition("B", "26", "D008")))
        whyUnknown(dumping) shouldBe "no rule for type 552"
        whyUnknown(Invented("277", series = "A", components = emptyList())) shouldBe "no rule for type 277"
    }

    @Test
    fun `a control becomes one group for each condition code`() {
        val control = control(
            condition("B", "26", "Y053"),
            condition("C", "26", "Y956"),
            condition("B", "26", "Y926"),
            condition("B", "06"),
            condition("C", "06"),
        )
        folder.read(control).shouldBeInstanceOf<Measure.Control>().groups shouldBe listOf(
            ConditionGroup("B", setOf(DocumentCode("Y053"), DocumentCode("Y926"))),
            ConditionGroup("C", setOf(DocumentCode("Y956"))),
        )
    }

    @Test
    fun `an unknown action makes the whole control unknown`() {
        whyUnknown(control(condition("B", "26", "Y053"), condition("Y", "29", "Y920"))) shouldContain "29"
    }

    @Test
    fun `an acceptance without a document, or a refusal with one, is unknown`() {
        whyUnknown(control(condition("B", "26", "Y053"), condition("B", "26"))) shouldContain "26"
        whyUnknown(control(condition("B", "26", "Y053"), condition("B", "06", "C990"))) shouldContain "06"
    }

    @Test
    fun `a condition that depends on an amount is unknown`() {
        whyUnknown(control(condition("B", "26", "Y053", amount = "5.0"))) shouldContain "amount"
        whyUnknown(control(condition("B", "26", "Y053"), condition("B", "06", amount = "5.0"))) shouldContain "amount"
    }

    @Test
    fun `a control without conditions, or with a group that accepts nothing, is unknown`() {
        whyUnknown(control()) shouldContain "no condition"
        whyUnknown(control(condition("B", "26", "Y053"), condition("C", "06"))) shouldContain "C"
    }

    @Test
    fun `a control for one additional code only is unknown`() {
        whyUnknown(control(condition("B", "26", "Y053"), additionalCode = "4099")) shouldContain "4099"
    }
}
