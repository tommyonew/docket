package dev.docket.domain.duty

import dev.docket.domain.duty.Reason.AmountTooLarge
import dev.docket.domain.duty.Reason.CodeNotFound
import dev.docket.domain.duty.Reason.DocumentMissing
import dev.docket.domain.duty.Reason.DutyNotInPercent
import dev.docket.domain.duty.Reason.NoSingleBaseDuty
import dev.docket.domain.duty.Reason.NoSingleVat
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.Measure
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

private const val LIMIT = 1_000_000_000L
private val customsValue = AmountTooLarge(1, "Customs value")
private val vatValue = AmountTooLarge(1, "VAT value")
private val total = AmountTooLarge(null, "Total")

/** Rule D13: an amount of more than 10 million pounds goes to a person. */
class AmountTooLargeTest {
    /** Every line has code B, with these two rates and whatever else is given. */
    private fun assess(invoice: Invoice, duty: Long, vat: Long, vararg others: Measure): Assessed {
        val approvals = invoice.lines.associate { it.number to approval(CODE_B) }
        return assess(invoice, approvals, tariff(entry(CODE_B, baseDuty(duty), vat(vat), *others)), DAY)
    }

    private fun reasonsOf(assessed: Assessed): List<Reason> = assessed.shouldBeInstanceOf<Assessed.Unclear>().reasons

    private fun assessmentOf(assessed: Assessed): Assessment = assessed.shouldBeInstanceOf<Assessed.Done>().assessment

    @Test
    fun `a customs value may reach the limit but not pass it`() {
        val reached = assess(invoice(line(1, LIMIT - 1), transport = 1), 0, 200_000)
        assessmentOf(reached).lines.single().customsValue shouldBe Pence(LIMIT)
        reasonsOf(assess(invoice(line(1, LIMIT - 1), transport = 2), 0, 200_000)) shouldBe listOf(customsValue)
    }

    @Test
    fun `a VAT value may reach the limit but not pass it`() {
        val reached = assess(invoice(line(1, 500_000_000)), 1_000_000, 0)
        assessmentOf(reached).lines.single().vatValue shouldBe Pence(LIMIT)
        reasonsOf(assess(invoice(line(1, 500_000_001)), 1_000_000, 0)) shouldBe listOf(vatValue)
    }

    @Test
    fun `costs after the border can take a VAT value over the limit`() {
        reasonsOf(assess(invoice(line(1, LIMIT), costs = 1), 0, 0)) shouldBe listOf(vatValue)
    }

    @Test
    fun `a duty that is too large by itself takes the VAT value and the total with it`() {
        reasonsOf(assess(invoice(line(1, 900_000_000)), 2_000_000, 0)) shouldBe listOf(vatValue, total)
    }

    @Test
    fun `duty and VAT of all lines together may reach the limit but not pass it`() {
        val lines = arrayOf(line(1, 400_000_000), line(2, 400_000_000), line(3, 200_000_000))
        assessmentOf(assess(invoice(*lines), 1_000_000, 0)).total shouldBe Pence(LIMIT)
        reasonsOf(assess(invoice(*lines, transport = 1), 1_000_000, 0)) shouldBe listOf(total)
    }

    @Test
    fun `the total counts the VAT too`() {
        val lines = arrayOf(line(1, 400_000_000), line(2, 400_000_000))
        reasonsOf(assess(invoice(*lines), 1_000_000, 200_000)) shouldBe listOf(total)
    }

    @Test
    fun `a rate beyond every number goes to a person too`() {
        reasonsOf(assess(invoice(line(1, 100)), Long.MAX_VALUE, 0)) shouldBe listOf(vatValue, total)
        reasonsOf(assess(invoice(line(1, 100), line(2, 100)), 0, Long.MAX_VALUE)) shouldBe listOf(total)
    }

    @Test
    fun `D9 it comes together with the other reasons of the same line`() {
        val control = control(setOf(Y053))
        val missing = DocumentMissing(1, "measure 724", setOf(Y053))
        reasonsOf(assess(invoice(line(1, 950_000_000)), 120_000, 0, control)) shouldBe listOf(missing, vatValue)
        val nowhere = assess(invoice(line(1, LIMIT), transport = 1), mapOf(1 to approval(CODE_A)), tariff(), DAY)
        reasonsOf(nowhere) shouldBe listOf(CodeNotFound(1), customsValue)
    }

    @Test
    fun `D9 the total is named even when another line has no rates yet`() {
        val lines = arrayOf(line(1, 400_000_000), line(2, 400_000_000), line(3, 100))
        val approvals = mapOf(1 to approval(CODE_B), 2 to approval(CODE_B), 3 to approval(CODE_A))
        val tariff = tariff(entry(CODE_B, baseDuty(1_000_000), vat(200_000)))
        reasonsOf(assess(invoice(*lines), approvals, tariff, DAY)) shouldBe listOf(CodeNotFound(3), total)
    }

    @Test
    fun `D9 a VAT value needs no VAT rate to be too large`() {
        val invoice = invoice(line(1, 950_000_000))
        val noVat = tariff(entry(CODE_B, baseDuty(120_000)))
        val withoutVat = assess(invoice, mapOf(1 to approval(CODE_B)), noVat, DAY)
        reasonsOf(withoutVat) shouldBe listOf(NoSingleVat(1, 0), vatValue)
        reasonsOf(assess(invoice, 120_000, 200_000, vat(50_000))) shouldBe listOf(NoSingleVat(1, 2), vatValue)
    }

    @Test
    fun `D9 the total counts the duty of a line that has no VAT rate or a VAT value that is too large`() {
        val lines = arrayOf(line(1, 400_000_000), line(2, 400_000_000), line(3, 200_000_000))
        val approvals = lines.associate { it.number to approval(CODE_B) }
        val noVat = tariff(entry(CODE_B, baseDuty(1_000_000)))
        reasonsOf(assess(invoice(*lines, transport = 1), approvals, noVat, DAY)) shouldBe
            listOf(NoSingleVat(1, 0), NoSingleVat(2, 0), NoSingleVat(3, 0), total)
        reasonsOf(assess(invoice(line(1, 600_000_000), line(2, 400_000_000)), 900_000, 200_000)) shouldBe
            listOf(vatValue, total)
    }

    @Test
    fun `D9 the total counts a line that also misses a document`() {
        val lines = arrayOf(line(1, 400_000_000), line(2, 400_000_000))
        val missing = DocumentMissing(1, "measure 724", setOf(Y053))
        reasonsOf(assess(invoice(*lines), 1_000_000, 200_000, control(setOf(Y053)))) shouldBe
            listOf(missing, missing.copy(line = 2), total)
    }

    @Test
    fun `D9 every line that is too large is named`() {
        val invoice = invoice(line(1, 500_000_000), line(2, 500_000_000), transport = LIMIT)
        reasonsOf(assess(invoice, 100_000, 0)) shouldBe listOf(vatValue, vatValue.copy(line = 2))
    }

    /** One line with code B, and only these measures in the tariff. */
    private fun reasonsWith(invoice: Invoice, vararg measures: Measure): List<Reason> =
        reasonsOf(assess(invoice, mapOf(1 to approval(CODE_B)), tariff(entry(CODE_B, *measures)), DAY))

    @Test
    fun `D9 a customs value needs no rate to be too large`() {
        val invoice = invoice(line(1, LIMIT), transport = 1)
        reasonsWith(invoice, vat(200_000)) shouldBe listOf(NoSingleBaseDuty(1, 0), customsValue)
        reasonsWith(invoice, dutyByWeight(), vat(200_000)) shouldBe
            listOf(DutyNotInPercent(1, "5 GBP / kg"), customsValue)
        reasonsWith(invoice, baseDuty(120_000)) shouldBe listOf(NoSingleVat(1, 0), customsValue)
    }

    /** Goods and costs pass the limit together, so a duty of 0% in place of the unknown one would show here. */
    @Test
    fun `a VAT value is not checked before its duty is known`() {
        val invoice = invoice(line(1, 900_000_000), costs = 200_000_000)
        reasonsWith(invoice, vat(200_000)) shouldBe listOf(NoSingleBaseDuty(1, 0))
        reasonsWith(invoice, baseDuty(120_000), baseDuty(0), vat(200_000)) shouldBe listOf(NoSingleBaseDuty(1, 2))
        reasonsWith(invoice, dutyByWeight(), vat(200_000)) shouldBe listOf(DutyNotInPercent(1, "5 GBP / kg"))
    }

    /** Each pair of rates holds one that would pass a limit, in both orders. */
    @Test
    fun `no amount is based on one of two rates`() {
        val duties = listOf(baseDuty(120_000), baseDuty(0))
        listOf(duties, duties.reversed()).forEach { (first, second) ->
            val tariff = tariff(entry(CODE_B, first, second, vat(200_000)))
            reasonsOf(assess(invoice(line(1, 950_000_000)), mapOf(1 to approval(CODE_B)), tariff, DAY)) shouldBe
                listOf(NoSingleBaseDuty(1, 2))
        }
        val vats = listOf(vat(1_200_000), vat(200_000))
        listOf(vats, vats.reversed()).forEach { (first, second) ->
            val tariff = tariff(entry(CODE_B, baseDuty(0), first, second))
            reasonsOf(assess(invoice(line(1, LIMIT)), mapOf(1 to approval(CODE_B)), tariff, DAY)) shouldBe
                listOf(NoSingleVat(1, 2))
        }
    }

    @Test
    fun `D9 the same reason is named once`() {
        val twice = arrayOf(control(setOf(Y053)), control(setOf(Y053)))
        reasonsOf(assess(invoice(line(1, 100)), 0, 0, *twice)) shouldBe
            listOf(DocumentMissing(1, "measure 724", setOf(Y053)))
    }

    /** The line number is the only thing that differs between lines, so the wrong one would show here. */
    @Test
    fun `the reason names the line that is too large`() {
        val invoice = invoice(line(1, 100), line(2, 950_000_000))
        reasonsOf(assess(invoice, 120_000, 0)) shouldBe listOf(AmountTooLarge(2, "VAT value"))
        val withTransport = invoice(line(1, 1), line(2, LIMIT - 1), transport = 2)
        reasonsOf(assess(withTransport, 0, 0)) shouldBe listOf(AmountTooLarge(2, "Customs value"))
    }

    @Test
    fun `random costs lead to an answer and never to an exception`() = runBlocking<Unit> {
        val values = Arb.list(Arb.long(1L..100_000_000L), 1..10)
        val costs = Arb.long(0L..LIMIT)
        val rates = Arb.long(0L..3_000_000L)
        checkAll(values, costs, costs, rates, rates) { pence, transport, after, duty, vat ->
            val lines = pence.mapIndexed { index, value -> line(index + 1, value) }.toTypedArray()
            when (val assessed = assess(invoice(*lines, transport = transport, costs = after), duty, vat)) {
                is Assessed.Done -> assessed.assessment.lines.size shouldBe lines.size
                is Assessed.Unclear -> assessed.reasons.filterNot { it is AmountTooLarge } shouldBe emptyList()
                is Assessed.CodesMissing -> error("every line has a code")
            }
        }
    }
}
