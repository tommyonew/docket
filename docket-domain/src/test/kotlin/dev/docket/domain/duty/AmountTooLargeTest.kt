package dev.docket.domain.duty

import dev.docket.domain.duty.Reason.AmountTooLarge
import dev.docket.domain.duty.Reason.CodeNotFound
import dev.docket.domain.duty.Reason.DocumentMissing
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
    fun `a duty that is too large by itself is a VAT value that is too large`() {
        reasonsOf(assess(invoice(line(1, 900_000_000)), 2_000_000, 0)) shouldBe listOf(vatValue)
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
        reasonsOf(assess(invoice(line(1, 100)), Long.MAX_VALUE, 0)) shouldBe listOf(vatValue)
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
    fun `every invoice that the types allow gets an answer`() = runBlocking<Unit> {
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
