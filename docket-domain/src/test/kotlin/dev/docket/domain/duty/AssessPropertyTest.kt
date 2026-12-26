package dev.docket.domain.duty

import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** The amounts stay far below 10 million pounds, so no sum comes near the limit. */
class AssessPropertyTest {
    private val rates = Arb.long(0L..1_000_000L)
    private val costs = Arb.long(0L..50_000_000L)
    private val lineValues = Arb.list(Arb.long(1L..1_000_000L), 1..50)

    private fun assessment(values: List<Long>, transport: Long, costs: Long, duty: Long, vat: Long): Assessment {
        val lines = values.mapIndexed { index, pence -> line(index + 1, pence) }.toTypedArray()
        val approvals = lines.associate { it.number to approval(CODE_B) }
        val tariff = tariff(entry(CODE_B, baseDuty(duty), vat(vat)))
        return assess(invoice(*lines, transport = transport, costs = costs), approvals, tariff, DAY)
            .shouldBeInstanceOf<Assessed.Done>().assessment
    }

    private fun percent(amount: Long, perMillion: Long): Long = (amount * perMillion + 500_000) / 1_000_000

    @Test
    fun `the steps of a line lead to its duty and VAT`() = runBlocking<Unit> {
        checkAll(lineValues, costs, costs, rates, rates) { values, transport, after, duty, vat ->
            assessment(values, transport, after, duty, vat).lines.forEach { line ->
                val step = line.steps.associate { it.label to it.amount.value }
                val customsValue = step.getValue("Value") + step.getValue("Share of transport")
                line.customsValue.value shouldBe customsValue
                line.duty.value shouldBe percent(customsValue, duty)
                line.vatValue.value shouldBe
                    customsValue + step.getValue("Duty") + step.getValue("Share of costs after the border")
                line.vat.value shouldBe percent(step.getValue("VAT value"), vat)
                step.getValue("VAT") shouldBe line.vat.value
            }
        }
    }

    @Test
    fun `every penny of the two costs reaches a line`() = runBlocking<Unit> {
        checkAll(lineValues, costs, costs) { values, transport, after ->
            val steps = assessment(values, transport, after, 60_000, 200_000).lines.flatMap { it.steps }
            steps.filter { it.label == "Share of transport" }.sumOf { it.amount.value } shouldBe transport
            steps.filter { it.label == "Share of costs after the border" }.sumOf { it.amount.value } shouldBe after
        }
    }

    @Test
    fun `on an invoice with one line, more transport never lowers the duty`() = runBlocking<Unit> {
        checkAll(Arb.long(1L..1_000_000L), costs, costs, rates) { value, transport, more, rate ->
            val before = assessment(listOf(value), transport, 0, rate, 200_000).duty.value
            assessment(listOf(value), transport + more, 0, rate, 200_000).duty.value shouldBeGreaterThanOrEqual before
        }
    }
}
