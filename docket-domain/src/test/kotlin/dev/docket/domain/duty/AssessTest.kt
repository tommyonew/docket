package dev.docket.domain.duty

import dev.docket.domain.duty.Reason.CodeNotFound
import dev.docket.domain.duty.Reason.DocumentMissing
import dev.docket.domain.duty.Reason.DutyNotInPercent
import dev.docket.domain.duty.Reason.NoSingleBaseDuty
import dev.docket.domain.duty.Reason.NoSingleVat
import dev.docket.domain.duty.Reason.NotDeclarable
import dev.docket.domain.duty.Reason.UnknownMeasure
import dev.docket.domain.money.Pence
import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.Area
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.LocalDate

private val C085 = DocumentCode("C085")
private val N990 = DocumentCode("N990")

/** Rules D1 to D9. The amounts of D10 to D12 are in [WorkedExampleTest]. */
class AssessTest {
    /** One line of 100 pounds from the US with code B, and only these measures in the tariff. */
    private fun assessOneLine(
        vararg measures: Measure,
        documents: Set<DocumentCode> = emptySet(),
        on: LocalDate = DAY,
    ): Assessed {
        val approvals = mapOf(1 to approval(CODE_B, documents))
        return assess(invoice(line(1, 10_000)), approvals, tariff(entry(CODE_B, *measures)), on)
    }

    private fun reasonsOf(assessed: Assessed): List<Reason> = assessed.shouldBeInstanceOf<Assessed.Unclear>().reasons

    private fun lineOf(assessed: Assessed): LineAssessment =
        assessed.shouldBeInstanceOf<Assessed.Done>().assessment.lines.single()

    @Test
    fun `D1 a line without an approval is named, and nothing is assessed`() {
        val invoice = invoice(line(1, 100), line(2, 100), line(3, 100))
        val assessed = assess(invoice, mapOf(2 to approval(CODE_B)), tariff(exampleB), DAY)
        assessed shouldBe Assessed.CodesMissing(listOf(1, 3))
    }

    @Test
    fun `D2 a code that is not in the tariff goes to a person`() {
        val assessed = assess(invoice(line(1, 100)), mapOf(1 to approval(CODE_A)), tariff(exampleB), DAY)
        reasonsOf(assessed) shouldBe listOf(CodeNotFound(1))
    }

    @Test
    fun `D2 a tariff that answers with another code is a broken program`() {
        val approvals = mapOf(1 to approval(CODE_A))
        shouldThrow<IllegalStateException> { assess(invoice(line(1, 100)), approvals, { exampleB }, DAY) }
            .message shouldBe "the tariff was asked for 1111111111 and answered with 2222222222"
    }

    @Test
    fun `D2 a heading goes to a person even when it has rates`() {
        val heading = tariff(entry(CODE_B, baseDuty(120_000), vat(200_000), declarable = false))
        val assessed = assess(invoice(line(1, 100)), mapOf(1 to approval(CODE_B)), heading, DAY)
        reasonsOf(assessed) shouldBe listOf(NotDeclarable(1))
    }

    @Test
    fun `D3 a measure for another country does not count`() {
        val norway = info("103", area = Area("NO", setOf(NORWAY), emptySet()))
        lineOf(assessOneLine(baseDuty(120_000), baseDuty(0, norway), vat(200_000))).duty shouldBe Pence(1_200)
    }

    @Test
    fun `D3 an excluded country is not covered`() {
        val allButUs = info("103", area = WORLD.copy(excluded = setOf(US)))
        reasonsOf(assessOneLine(baseDuty(120_000, allButUs), vat(200_000))) shouldBe listOf(NoSingleBaseDuty(1, 0))
    }

    @Test
    fun `D3 a measure counts on its first and last day`() {
        val twoDays = baseDuty(120_000, info("103", from = DAY, until = DAY.plusDays(1)))
        listOf(DAY, DAY.plusDays(1)).forEach { day ->
            lineOf(assessOneLine(twoDays, vat(200_000), on = day)).duty shouldBe Pence(1_200)
        }
        listOf(DAY.minusDays(1), DAY.plusDays(2)).forEach { day ->
            reasonsOf(assessOneLine(twoDays, vat(200_000), on = day)) shouldBe listOf(NoSingleBaseDuty(1, 0))
        }
    }

    @Test
    fun `D3 each line is looked up with its own origin`() {
        val forUs = baseDuty(120_000, info("103", area = Area("US", setOf(US), emptySet())))
        val forNorway = baseDuty(0, info("103", area = Area("NO", setOf(NORWAY), emptySet())))
        val invoice = invoice(line(1, 10_000, US), line(2, 10_000, NORWAY))
        val approvals = mapOf(1 to approval(CODE_B), 2 to approval(CODE_B))
        val assessed = assess(invoice, approvals, tariff(entry(CODE_B, forUs, forNorway, vat(200_000))), DAY)
        assessed.shouldBeInstanceOf<Assessed.Done>().assessment.lines.map { it.duty } shouldBe
            listOf(Pence(1_200), Pence(0))
    }

    @Test
    fun `D3 a standard VAT that has ended does not count`() {
        val ended = vat(50_000, info = info("305", until = DAY.minusDays(1)))
        lineOf(assessOneLine(baseDuty(120_000), ended, vat(200_000))).vat shouldBe Pence(2_240)
    }

    @Test
    fun `D3 a control for another country asks for no document`() {
        val norway = control(setOf(Y053), info = info("724", area = Area("NO", setOf(NORWAY), emptySet())))
        lineOf(assessOneLine(baseDuty(120_000), vat(200_000), norway)).duty shouldBe Pence(1_200)
    }

    @Test
    fun `D3 a relief or a VAT rate with a code that does not count is not listed`() {
        val norway = Area("NO", setOf(NORWAY), emptySet())
        val relief = Measure.Relief(info("117", area = norway), DutyAmount.Percent(Rate(0)))
        val zero = vat(0, "VATZ", info("305", until = DAY.minusDays(1)))
        lineOf(assessOneLine(baseDuty(120_000), vat(200_000), relief, zero)).reliefsNotClaimed shouldBe emptyList()
    }

    @Test
    fun `D4 no base duty or two of them go to a person`() {
        reasonsOf(assessOneLine(vat(200_000))) shouldBe listOf(NoSingleBaseDuty(1, 0))
        reasonsOf(assessOneLine(baseDuty(60_000), baseDuty(60_000), vat(200_000))) shouldBe
            listOf(NoSingleBaseDuty(1, 2))
    }

    @Test
    fun `D4 a duty that is not a percentage goes to a person`() {
        val byWeight = Measure.BaseDuty(info("103"), DutyAmount.Other("92.00 GBP / 100 kg"))
        reasonsOf(assessOneLine(byWeight, vat(200_000))) shouldBe listOf(DutyNotInPercent(1, "92.00 GBP / 100 kg"))
    }

    @Test
    fun `D4 two base duties do not hide that one of them is not a percentage`() {
        reasonsOf(assessOneLine(baseDuty(120_000), dutyByWeight(), vat(200_000))) shouldBe
            listOf(NoSingleBaseDuty(1, 2), DutyNotInPercent(1, "5 GBP / kg"))
    }

    @Test
    fun `D5 no standard VAT or two of them go to a person`() {
        reasonsOf(assessOneLine(baseDuty(120_000), vat(0, "VATZ"))) shouldBe listOf(NoSingleVat(1, 0))
        reasonsOf(assessOneLine(baseDuty(120_000), vat(200_000), vat(50_000))) shouldBe listOf(NoSingleVat(1, 2))
    }

    @Test
    fun `D5 a VAT rate with a code is listed as not claimed`() {
        val zero = vat(0, "VATZ", info("305", "VAT zero rate"))
        val line = lineOf(assessOneLine(baseDuty(120_000), vat(200_000), zero))
        line.vat shouldBe Pence(2_240)
        line.reliefsNotClaimed shouldBe listOf("VAT zero rate (VATZ)")
    }

    @Test
    fun `D6 a control without its document goes to a person with the accepted codes`() {
        val gases = control(setOf(C085, Y053), info = info("724", "Control of fluorinated gases"))
        val assessed = assessOneLine(baseDuty(120_000), vat(200_000), gases, documents = setOf(N990))
        reasonsOf(assessed) shouldBe listOf(DocumentMissing(1, "Control of fluorinated gases", setOf(C085, Y053)))
    }

    @Test
    fun `D6 one of the accepted codes is enough`() {
        val either = control(setOf(C085, Y053))
        val assessed = assessOneLine(baseDuty(120_000), vat(200_000), either, documents = setOf(Y053))
        lineOf(assessed).duty shouldBe Pence(1_200)
    }

    @Test
    fun `D6 each condition group needs a document of its own`() {
        val both = control(setOf(Y053), setOf(C085))
        reasonsOf(assessOneLine(baseDuty(120_000), vat(200_000), both, documents = setOf(Y053))) shouldBe
            listOf(DocumentMissing(1, "measure 724", setOf(C085)))
    }

    @Test
    fun `D6 two controls of the same type each need their document`() {
        val controls = arrayOf(control(setOf(Y053)), control(setOf(C085)))
        val withFirst = assessOneLine(baseDuty(120_000), vat(200_000), *controls, documents = setOf(Y053))
        reasonsOf(withFirst) shouldBe listOf(DocumentMissing(1, "measure 724", setOf(C085)))
        val withSecond = assessOneLine(baseDuty(120_000), vat(200_000), *controls, documents = setOf(C085))
        reasonsOf(withSecond) shouldBe listOf(DocumentMissing(1, "measure 724", setOf(Y053)))
        val withBoth = assessOneLine(baseDuty(120_000), vat(200_000), *controls, documents = setOf(Y053, C085))
        lineOf(withBoth).duty shouldBe Pence(1_200)
    }

    @Test
    fun `D7 a relief changes no amount and is listed as not claimed`() {
        val relief = Measure.Relief(info("117", "Suspension for ships"), DutyAmount.Percent(Rate(0)))
        val with = lineOf(assessOneLine(baseDuty(120_000), vat(200_000), relief))
        with.duty shouldBe Pence(1_200)
        with.vat shouldBe Pence(2_240)
        with.reliefsNotClaimed shouldBe listOf("Suspension for ships")
    }

    @Test
    fun `D7 a relief that is not a percentage is no reason, because nobody claims it`() {
        val byWeight = Measure.Relief(info("117", "Quota for poultry"), DutyAmount.Other("46.00 GBP / 100 kg"))
        val line = lineOf(assessOneLine(baseDuty(120_000), vat(200_000), byWeight))
        line.duty shouldBe Pence(1_200)
        line.reliefsNotClaimed shouldBe listOf("Quota for poultry")
    }

    @Test
    fun `D7 a relief is listed on its own line only`() {
        val relief = Measure.Relief(info("117", "Suspension for ships"), DutyAmount.Percent(Rate(0)))
        val withRelief = entry(CODE_A, baseDuty(60_000), vat(200_000), relief)
        val approvals = mapOf(1 to approval(CODE_B), 2 to approval(CODE_A))
        val assessed = assess(invoice(line(1, 100), line(2, 100)), approvals, tariff(withRelief, exampleB), DAY)
        assessed.shouldBeInstanceOf<Assessed.Done>().assessment.lines.map { it.reliefsNotClaimed } shouldBe
            listOf(emptyList(), listOf("Suspension for ships"))
    }

    @Test
    fun `D8 an unknown measure that counts goes to a person`() {
        val dumping = Measure.Unknown(info("552", "Definitive anti-dumping duty"), "no rule for type 552")
        reasonsOf(assessOneLine(baseDuty(120_000), vat(200_000), dumping)) shouldBe
            listOf(UnknownMeasure(1, "552", "Definitive anti-dumping duty"))
    }

    @Test
    fun `D8 every unknown measure of a line is named`() {
        val unit = Measure.Unknown(info("109", "Supplementary unit"), "no rule for type 109")
        val more = Measure.Unknown(info("695", "Additional duties"), "no rule for type 695")
        reasonsOf(assessOneLine(baseDuty(120_000), vat(200_000), unit, more)) shouldBe
            listOf(UnknownMeasure(1, "109", "Supplementary unit"), UnknownMeasure(1, "695", "Additional duties"))
    }

    @Test
    fun `D8 an unknown measure that does not count is no reason`() {
        val ended = Measure.Unknown(info("552", until = DAY.minusDays(1)), "no rule for type 552")
        lineOf(assessOneLine(baseDuty(120_000), vat(200_000), ended)).duty shouldBe Pence(1_200)
    }

    @Test
    fun `D9 every reason names its own line`() {
        val nowhere = CommodityCode("3333333333")
        val heading = CommodityCode("4444444444")
        val messy = CommodityCode("5555555555")
        val odd = CommodityCode("6666666666")
        val byWeight = Measure.BaseDuty(info("103"), DutyAmount.Other("5 GBP / kg"))
        val tariff = tariff(
            exampleB,
            entry(heading, declarable = false),
            entry(messy, vat(200_000), vat(50_000), control(setOf(Y053))),
            entry(odd, byWeight, vat(200_000), Measure.Unknown(info("552"), "no rule for type 552")),
        )
        val codes = listOf(CODE_B, nowhere, heading, messy, odd)
        val approvals = codes.withIndex().associate { (index, code) -> index + 1 to approval(code) }
        val invoice = invoice(line(1, 100), line(2, 100), line(3, 100), line(4, 100), line(5, 100))
        reasonsOf(assess(invoice, approvals, tariff, DAY)) shouldBe listOf(
            CodeNotFound(2),
            NotDeclarable(3),
            NoSingleBaseDuty(4, 0),
            NoSingleVat(4, 2),
            DocumentMissing(4, "measure 724", setOf(Y053)),
            DutyNotInPercent(5, "5 GBP / kg"),
            UnknownMeasure(5, "552", "measure 552"),
        )
    }

    @Test
    fun `D9 nothing goes to a person without a reason`() {
        shouldThrow<IllegalArgumentException> { Assessed.Unclear(emptyList()) }
    }

    @Test
    fun `D9 all reasons of all lines come at once`() {
        val byWeight = Measure.BaseDuty(info("103"), DutyAmount.Other("5 GBP / kg"))
        val unknown = Measure.Unknown(info("552"), "no rule for type 552")
        val messy = entry(CODE_A, byWeight, unknown, control(setOf(Y053)))
        val invoice = invoice(line(1, 100), line(2, 100), line(3, 100))
        val approvals = mapOf(1 to approval(CODE_A), 2 to approval(CODE_B), 3 to approval(CODE_A, setOf(Y053)))
        reasonsOf(assess(invoice, approvals, tariff(messy, exampleB), DAY)) shouldBe listOf(
            NoSingleVat(1, 0),
            DutyNotInPercent(1, "5 GBP / kg"),
            UnknownMeasure(1, "552", "measure 552"),
            DocumentMissing(1, "measure 724", setOf(Y053)),
            NoSingleVat(3, 0),
            DutyNotInPercent(3, "5 GBP / kg"),
            UnknownMeasure(3, "552", "measure 552"),
        )
    }
}
