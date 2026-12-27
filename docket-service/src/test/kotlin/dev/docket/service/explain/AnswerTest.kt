package dev.docket.service.explain

import dev.docket.domain.tariff.CommodityCode
import dev.docket.service.tariff.TariffReader
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** With the saved files of the real tariff. Every expected text was typed in by hand. */
class AnswerTest {
    private val tariff = TariffReader(Path.of(System.getProperty("docket.root"), "tariff"))

    /** Goods worth 1,000 pounds from the US, on the day of the files, when nothing else is typed. */
    private fun answer(code: String, vararg typed: Pair<String, String>): Answer {
        val usual = mapOf("code" to code, "origin" to "US", "value" to "1000", "docs" to "", "on" to "2026-12-26")
        return answer((usual + typed).map { (name, value) -> "$name=$value" }, tariff)
    }

    private fun textOf(answer: Answer): String = answer.shouldBeInstanceOf<Answer.Explained>().text

    /** The list under the sentence about the person. */
    private fun reasonsIn(answer: Answer): List<String> =
        textOf(answer).substringAfter("A person must decide first:\n").substringBefore("\n\n").lines()

    @Test
    fun `every amount comes with its reason, and the source with its day`() {
        val rounded = "rounded to a whole penny with half a penny up, which is a choice of this project"
        textOf(answer("7612100000", "value" to "8000", "docs" to "Y053,Y956,Y976")) shouldBe """
            7612100000: Collapsible tubular containers
            Goods worth £8,000.00 from US, on 2026-12-26
            Documents named: Y053, Y956, Y976

            Value                                £8,000.00  from the invoice
            Share of transport                       £0.00  transport to the border, split over the lines by their value
            Customs value                        £8,000.00  value + share of transport
            Duty                                   £480.00  6% of the customs value, $rounded
            Share of costs after the border          £0.00  costs after the border, split in the same way
            VAT value                            £8,480.00  customs value + duty + share of costs after the border
            VAT                                  £1,696.00  20% of the VAT value, $rounded
            Duty and VAT together                £2,176.00

            Not claimed, because only a person can say that it applies:
            - Suspension - goods for certain categories of ships, boats and other vessels and for drilling or production platforms
            - Airworthiness tariff suspension

            Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/7612100000, fetched on 2026-12-26
            Contains public sector information licensed under the Open Government Licence v3.0.
        """.trimIndent()
    }

    @Test
    fun `a day after the file was fetched has a warning before the amounts`() {
        val later = textOf(answer("6113001000", "on" to "2026-12-27"))
        later shouldContain """
            Goods worth £1,000.00 from US, on 2026-12-27

            Warning: the tariff may have changed since it was fetched on 2026-12-26, so this answer can be wrong.

            Value
        """.trimIndent()
        later shouldContain "Duty and VAT together                  £296.00"
        later shouldContain "6113001000, fetched on 2026-12-26"
    }

    @Test
    fun `a day after the file was fetched has the same warning when a person must decide`() {
        textOf(answer("8518290010", "on" to "2031-06-01")) shouldContain """
            on 2031-06-01

            Warning: the tariff may have changed since it was fetched on 2026-12-26, so this answer can be wrong.

            A person must decide first:
        """.trimIndent()
    }

    @Test
    fun `the day of the file has no warning`() {
        textOf(answer("6113001000", "on" to "2026-12-26")) shouldNotContain "Warning"
    }

    /** The supplementary unit of the loudspeakers counts from 2026-04-16. The file cannot say what counted before. */
    @Test
    fun `a day before the file was fetched is refused, with both days and no amount`() {
        listOf("2026-12-25", "2026-04-15", "2020-12-31").forEach { day ->
            answer("8518290010", "on" to day) shouldBe Answer.Refused(
                "There is no answer for $day. The tariff file of 8518290010 was fetched on 2026-12-26, " +
                    "and measures that ended before then are not in it. Ask for 2026-12-26 or a later day.",
            )
        }
    }

    @Test
    fun `a code without a file has no day to compare with`() {
        listOf("2020-12-31", "2031-06-01").forEach { day ->
            val text = textOf(answer("1234567890", "on" to day))
            text shouldContain "There is no tariff file for this code."
            text shouldNotContain "Warning"
        }
    }

    @Test
    fun `rates that count twice are said with their number`() {
        val entry = tariff.find(CommodityCode("6113001000")).shouldNotBeNull()
        val twice = entry.copy(measures = entry.measures + entry.measures)
        val words = listOf("code=6113001000", "origin=US", "value=1000", "on=2026-12-26")
        reasonsIn(answer(words, { twice })).shouldContainExactly(
            "- 2 base duties count for this origin and day, but it must be exactly one.",
            "- 2 standard VAT rates count for this origin and day, but it must be exactly one.",
        )
    }

    @Test
    fun `without the documents there is no amount, only what a person must decide`() {
        textOf(answer("7612100000", "value" to "8000", "docs" to "Y053")) shouldBe """
            7612100000: Collapsible tubular containers
            Goods worth £8,000.00 from US, on 2026-12-26
            Documents named: Y053

            A person must decide first:
            - Import control of fluorinated greenhouse gases: name one of the documents 9066, Y926, Y956, Y986. Each is a legal statement.
            - Import control of fluorinated greenhouse gases: name one of the documents 9066, Y123, Y124, Y926, Y976, Y986. Each is a legal statement.

            Tariff: https://www.trade-tariff.service.gov.uk/api/v2/commodities/7612100000, fetched on 2026-12-26
            Contains public sector information licensed under the Open Government Licence v3.0.
        """.trimIndent()
    }

    @Test
    fun `a duty by weight, a missing VAT rate and an unknown measure are said in plain English`() {
        reasonsIn(answer("0207541000", "docs" to "N853,C644")).shouldContainExactly(
            "- 0 standard VAT rates count for this origin and day, but it must be exactly one.",
            "- The duty is 92.00 GBP / 100 kg. Only a percentage can be calculated.",
        )
        reasonsIn(answer("8518290010")).shouldContainExactly(
            "- Supplementary unit (type 109) counts for these goods, and there is no rule for it.",
        )
    }

    @Test
    fun `a heading, a code without a file and an amount that is too large are said in plain English`() {
        reasonsIn(answer("6113000000")).shouldContainExactly(
            "- This is a heading, which is a group of codes. A declaration needs one of its codes.",
        )
        reasonsIn(answer("6113009000", "value" to "9000000")).shouldContainExactly(
            "- VAT value: more than £10,000,000.00.",
        )
        val nowhere = textOf(answer("1234567890"))
        nowhere shouldContain "- There is no tariff file for this code. To fetch one: make record CODE=1234567890"
        nowhere shouldNotContain "Tariff:"
    }

    /** The control of type 465 asks for a document, and the additional duty of 35% has no rule. */
    @Test
    fun `the origin that was typed decides which measures count`() {
        val fromRussia = answer("7612100000", "origin" to "RU", "docs" to "Y926")
        textOf(fromRussia) shouldContain "from RU"
        reasonsIn(fromRussia).shouldContainExactly(
            "- Restriction on entry into free circulation: name one of the documents 9011, 9022, 9064. " +
                "Each is a legal statement.",
            "- Additional duties (type 695) counts for these goods, and there is no rule for it.",
        )
    }

    @Test
    fun `a quota is listed on its last day and not on the next`() {
        fun quotas(day: String) = textOf(answer("7612100000", "origin" to "TR", "docs" to "Y926", "on" to day))
            .lines().count { it == "- Preferential tariff quota" }
        quotas("2026-12-31") shouldBe 1
        quotas("2027-01-01") shouldBe 0
    }

    @Test
    fun `goods without documents or reliefs have no line about them`() {
        val text = textOf(answer("7612100000", "origin" to "GG"))
        text shouldContain "Duty and VAT together                  £200.00"
        text shouldNotContain "Documents named"
        text shouldNotContain "Not claimed"
    }

    @Test
    fun `pennies are read exactly, and what is not clearly an amount is not understood`() {
        textOf(answer("6113001000", "value" to "1234.56")) shouldContain "Goods worth £1,234.56 from US"
        textOf(answer("6113001000", "value" to "10000000")) shouldContain "Goods worth £10,000,000.00 from US"
        val half = listOf("8000.005", "0.005")
        val unclear = listOf("8.000", "8,000", "8.0", "8000.", ".50", "1e3", "1e400000000", "")
        val impossible = listOf("-1", "0", "10000001", "99999999999999999999")
        (half + unclear + impossible).forEach { value ->
            answer("6113001000", "value" to value).shouldBeInstanceOf<Answer.NotUnderstood>()
        }
    }

    @Test
    fun `a wrong word is named in the answer`() {
        fun whyNot(answer: Answer) = answer.shouldBeInstanceOf<Answer.NotUnderstood>().why
        whyNot(answer("761210")) shouldContain "761210"
        whyNot(answer("7612100000", "origin" to "usa")) shouldContain "usa"
        whyNot(answer("7612100000", "docs" to "Y053,y956")) shouldContain "y956"
        whyNot(answer("7612100000", "value" to "much")) shouldContain "much"
        whyNot(answer("7612100000", "on" to "today")) shouldContain "today"
        whyNot(answer("7612100000", "on" to "")) shouldContain "is not a day"
        whyNot(answer(emptyList(), tariff)) shouldContain "10 digits"
    }

    /** Gradle splits a quoted 8 000 into two words, and 8 pounds would be a wrong answer. */
    @Test
    fun `a word that is not understood is never left out`() {
        val words = listOf("code=6113001000", "origin=US", "value=8", "docs=", "on=2026-12-26")
        answer(words, tariff).shouldBeInstanceOf<Answer.Explained>()
        listOf("000", "Y956", "transport=500", "value=9").forEach { word ->
            answer(words + word, tariff).shouldBeInstanceOf<Answer.NotUnderstood>().why shouldContain word
        }
    }
}
