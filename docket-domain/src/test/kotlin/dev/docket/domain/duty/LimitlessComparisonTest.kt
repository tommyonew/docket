package dev.docket.domain.duty

import dev.docket.domain.duty.Reason.AmountTooLarge
import dev.docket.domain.duty.Reason.NoSingleVat
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.math.BigInteger

private val LIMIT = 1_000_000_000.toBigInteger()

/** Compares `assess` with a calculation in [BigInteger], which has no limit and stops nowhere. */
class LimitlessComparisonTest {
    /** What one line comes to. Every second line has code A, which has no VAT rate. */
    private class Expected(line: Int, customsValue: BigInteger, costs: BigInteger, duty: Long, vat: Long) {
        private val dutyAmount = customsValue.percent(duty)
        private val vatValue = customsValue + dutyAmount + costs
        private val hasVat = line % 2 == 1
        private val customsFits = customsValue <= LIMIT

        val owed: BigInteger = when {
            !customsFits -> BigInteger.ZERO
            hasVat && vatValue <= LIMIT -> dutyAmount + vatValue.percent(vat)
            else -> dutyAmount
        }
        val reasons: List<Reason> = listOfNotNull(
            NoSingleVat(line, 0).takeIf { !hasVat },
            AmountTooLarge(line, "Customs value").takeIf { !customsFits },
            AmountTooLarge(line, "VAT value").takeIf { customsFits && vatValue > LIMIT },
        )
    }

    /** All lines are equal and the costs divide evenly, so the shares are known without the split. */
    @Test
    fun `the reasons and the total are those of a calculation without a limit`() = runBlocking<Unit> {
        val amounts = Arb.long(0L..1_000_000_000L)
        val rates = Arb.long(0L..1_500_000L)
        checkAll(Arb.int(1..12), amounts, amounts, amounts, rates, rates) { count, first, second, third, duty, vat ->
            val value = first / count + if (first < count) 1 else 0
            val transport = second / count
            val costs = third / count
            val lines = (1..count).map { line(it, value) }
            val invoice = invoice(*lines.toTypedArray(), transport = transport * count, costs = costs * count)
            val approvals = lines.associate { it.number to approval(if (it.number % 2 == 1) CODE_B else CODE_A) }
            val tariff = tariff(entry(CODE_B, baseDuty(duty), vat(vat)), entry(CODE_A, baseDuty(duty)))

            val customsValue = (value + transport).toBigInteger()
            val expected = lines.map { Expected(it.number, customsValue, costs.toBigInteger(), duty, vat) }
            val owed = expected.sumOf { it.owed }
            val total = listOf(AmountTooLarge(null, "Total")).filter { owed > LIMIT }
            val reasons = expected.flatMap { it.reasons } + total

            val assessed = assess(invoice, approvals, tariff, DAY)
            if (reasons.isEmpty()) {
                assessed.shouldBeInstanceOf<Assessed.Done>().assessment.total.value.toBigInteger() shouldBe owed
            } else {
                assessed shouldBe Assessed.Unclear(reasons)
            }
        }
    }
}

private fun BigInteger.percent(perMillion: Long): BigInteger =
    (this * perMillion.toBigInteger() + 500_000.toBigInteger()) / 1_000_000.toBigInteger()
