package dev.docket.service.tariff

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.Reason.DocumentMissing
import dev.docket.domain.duty.Reason.DutyNotInPercent
import dev.docket.domain.duty.Reason.NoSingleVat
import dev.docket.domain.duty.Reason.NotDeclarable
import dev.docket.domain.duty.Reason.UnknownMeasure
import dev.docket.domain.duty.assess
import dev.docket.domain.money.Pence
import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.Origin
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.time.LocalDate

private const val SHIPS = "Suspension - goods for certain categories of ships, boats and other vessels " +
    "and for drilling or production platforms"
private const val AIRCRAFT = "Airworthiness tariff suspension"

/** SPEC.md 7.3: six real tariff files, saved on December 26, 2026. Every expected value was typed in by hand. */
class GoldenTariffTest {
    private val tariff = TariffReader(Path.of(System.getProperty("docket.root"), "tariff"))

    private fun codes(vararg texts: String) = texts.map(::DocumentCode).toSet()

    /** One line of goods from the US, worth 1,000 pounds when nothing else is said. */
    private fun assess(code: String, documents: Set<DocumentCode> = emptySet(), pence: Long = 100_000): Assessed {
        val line = InvoiceLine(1, "goods", Pence(pence), Origin("US"))
        val approval = Approval(CommodityCode(code), documents, "Alex Example")
        val invoice = Invoice("INV-1", listOf(line), Pence(0), Pence(0))
        return assess(invoice, mapOf(1 to approval), tariff, LocalDate.of(2026, 12, 26))
    }

    private fun lineOf(assessed: Assessed): LineAssessment =
        assessed.shouldBeInstanceOf<Assessed.Done>().assessment.lines.single()

    private fun reasonsOf(assessed: Assessed): List<Reason> = assessed.shouldBeInstanceOf<Assessed.Unclear>().reasons

    @Test
    fun `aluminium tubes have 6 percent duty and 20 percent VAT`() {
        val line = lineOf(assess("7612100000", codes("Y053", "Y956", "Y976"), pence = 800_000))
        line.duty shouldBe Pence(48_000)
        line.vatValue shouldBe Pence(848_000)
        line.vat shouldBe Pence(169_600)
        line.reliefsNotClaimed shouldBe listOf(SHIPS, AIRCRAFT)
        line.source.fetchedOn shouldBe LocalDate.of(2026, 12, 26)
    }

    @Test
    fun `the control of aluminium tubes asks for three documents`() {
        val control = "Import control of fluorinated greenhouse gases"
        val b = DocumentMissing(1, control, codes("Y053", "Y054", "Y926", "Y986", "9066"))
        val c = DocumentMissing(1, control, codes("Y956", "Y926", "Y986", "9066"))
        val h = DocumentMissing(1, control, codes("Y123", "Y124", "Y976", "Y926", "Y986", "9066"))
        reasonsOf(assess("7612100000")) shouldBe listOf(b, c, h)
        reasonsOf(assess("7612100000", codes("Y053"))) shouldBe listOf(c, h)
    }

    @Test
    fun `other coated garments have 12 percent duty and list zero VAT as not claimed`() {
        val line = lineOf(assess("6113009000"))
        line.duty shouldBe Pence(12_000)
        line.vat shouldBe Pence(22_400)
        line.reliefsNotClaimed shouldBe listOf(SHIPS, "VAT zero rate (VATZ)")
    }

    @Test
    fun `garments with rubber-coated fabric have 8 percent duty`() {
        val line = lineOf(assess("6113001000"))
        line.duty shouldBe Pence(8_000)
        line.vat shouldBe Pence(21_600)
    }

    @Test
    fun `boneless poultry goes to a person because its duty is by weight`() {
        reasonsOf(assess("0207541000")) shouldBe listOf(
            NoSingleVat(1, 0),
            DocumentMissing(1, "Veterinary control", codes("C084", "N853", "Y930")),
            DutyNotInPercent(1, "92.00 GBP / 100 kg"),
            DocumentMissing(1, "Import control of organic products", codes("C644", "Y929")),
        )
    }

    @Test
    fun `loudspeakers for aircraft have 0 percent duty and a relief, but their supplementary unit is unknown`() {
        val measures = tariff.find(CommodityCode("8518290010")).shouldNotBeNull().measures
        measures.filter { it.info.typeId == "103" && it.info.area.covers(Origin("US")) }.shouldBeSingleton {
            it.shouldBeInstanceOf<Measure.BaseDuty>().duty shouldBe DutyAmount.Percent(Rate(0))
        }
        measures.filter { it.info.typeId == "119" }.shouldBeSingleton { it.shouldBeInstanceOf<Measure.Relief>() }
        reasonsOf(assess("8518290010")) shouldBe listOf(UnknownMeasure(1, "109", "Supplementary unit"))
    }

    @Test
    fun `a heading is not declarable`() {
        reasonsOf(assess("6113000000")) shouldBe listOf(NotDeclarable(1))
    }
}
