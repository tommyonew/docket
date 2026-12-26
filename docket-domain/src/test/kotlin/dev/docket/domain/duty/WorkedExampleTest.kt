package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

/** The table of SPEC.md 3.4, typed in number by number. */
class WorkedExampleTest {
    private val invoice = invoice(line(1, 800_000), line(2, 200_000), transport = 50_000, costs = 12_000)
    private val approvals = mapOf(1 to approval(CODE_A, setOf(Y053)), 2 to approval(CODE_B))

    private fun assessment(): Assessment =
        assess(invoice, approvals, tariff(exampleA, exampleB), DAY).shouldBeInstanceOf<Assessed.Done>().assessment

    @Test
    fun `line 1 comes out step by step`() {
        assessment().lines[0].steps.map { it.label to it.amount.value } shouldBe listOf(
            "Value" to 800_000L,
            "Share of transport" to 40_000L,
            "Customs value" to 840_000L,
            "Duty" to 50_400L,
            "Share of costs after the border" to 9_600L,
            "VAT value" to 900_000L,
            "VAT" to 180_000L,
        )
    }

    @Test
    fun `line 2 comes out step by step`() {
        assessment().lines[1].steps.map { it.label to it.amount.value } shouldBe listOf(
            "Value" to 200_000L,
            "Share of transport" to 10_000L,
            "Customs value" to 210_000L,
            "Duty" to 25_200L,
            "Share of costs after the border" to 2_400L,
            "VAT value" to 237_600L,
            "VAT" to 47_520L,
        )
    }

    @Test
    fun `a line carries its amounts, its code and its source`() {
        val line = assessment().lines[1]
        line.line shouldBe 2
        line.code shouldBe CODE_B
        line.customsValue shouldBe Pence(210_000)
        line.duty shouldBe Pence(25_200)
        line.vatValue shouldBe Pence(237_600)
        line.vat shouldBe Pence(47_520)
        assessment().lines.map { it.source } shouldBe listOf(sourceOf(CODE_A), sourceOf(CODE_B))
    }

    @Test
    fun `every step says where it comes from`() {
        assessment().lines[0].steps.map { it.because.substringBefore(", rounded") } shouldBe listOf(
            "from the invoice",
            "transport to the border, split over the lines by their value",
            "value + share of transport",
            "6% of the customs value",
            "costs after the border, split in the same way",
            "customs value + duty + share of costs after the border",
            "20% of the VAT value",
        )
    }

    @Test
    fun `the assessment names its own day, not the day of the tariff file`() {
        assessment().on shouldBe DAY
        assessment().lines[0].source.fetchedOn shouldBe DAY.minusDays(3)
    }

    @Test
    fun `duty, VAT and total add up over the lines`() {
        val assessment = assessment()
        assessment.on shouldBe DAY
        assessment.duty shouldBe Pence(75_600)
        assessment.vat shouldBe Pence(227_520)
        assessment.total shouldBe Pence(303_120)
    }

    /** By customs value, 101 and 304 pence here, the shares would be 0 and 2. */
    @Test
    fun `costs after the border are split by the value of the lines`() {
        val small = invoice(line(1, 100), line(2, 300), transport = 5, costs = 2)
        val done = assess(small, approvals, tariff(exampleA, exampleB), DAY).shouldBeInstanceOf<Assessed.Done>()
        val shares = done.assessment.lines.map { line ->
            line.steps.single { it.label == "Share of costs after the border" }.amount
        }
        shares shouldBe listOf(Pence(1), Pence(1))
    }

    @Test
    fun `a zero after the decimal point stays in the explanation`() {
        val rate = tariff(entry(CODE_B, baseDuty(60_500), vat(200_000)))
        val done = assess(invoice(line(1, 100)), mapOf(1 to approval(CODE_B)), rate, DAY)
        val steps = done.shouldBeInstanceOf<Assessed.Done>().assessment.lines.single().steps
        steps.single { it.label == "Duty" }.because shouldContain "6.05% of the customs value"
    }

    @Test
    fun `the duty and the VAT name their rate, and that the rounding is a choice of this project`() {
        val odd = tariff(entry(CODE_B, baseDuty(65_001), vat(200_000)))
        val done = assess(invoice(line(1, 100)), mapOf(1 to approval(CODE_B)), odd, DAY)
        val reasons = done.shouldBeInstanceOf<Assessed.Done>().assessment.lines.single().steps
            .associate { it.label to it.because }
        reasons.getValue("Duty") shouldContain "6.5001% of the customs value"
        reasons.getValue("VAT") shouldContain "20% of the VAT value"
        listOf("Duty", "VAT").forEach { reasons.getValue(it) shouldContain "a choice of this project" }
    }
}
