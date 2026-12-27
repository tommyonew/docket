package dev.docket.service.explain

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.duty.assess
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin
import dev.docket.domain.tariff.Tariff
import dev.docket.service.tariff.day
import java.math.BigDecimal
import java.time.LocalDate

/** What `make explain` answers. */
internal sealed interface Answer {
    data class Explained(val text: String) : Answer

    data class NotUnderstood(val why: String) : Answer

    /** The question is clear, but the saved tariff cannot answer it. */
    data class Refused(val why: String) : Answer
}

/** One line of goods, and the day for which the tariff is asked. */
internal class Question(val invoice: Invoice, val approval: Approval, val on: LocalDate)

private val NAMES = setOf("code", "origin", "value", "docs", "on")
private val AMOUNT = Regex("""[0-9]+(\.[0-9]{2})?""")
private val MAX_POUNDS = BigDecimal("10000000")

/** Explains the duty on one line of goods. Every word has the form name=value. */
internal fun answer(words: List<String>, tariff: Tariff): Answer {
    val question = try {
        question(typed(words))
    } catch (wrong: IllegalArgumentException) {
        return Answer.NotUnderstood(wrong.message.orEmpty())
    }
    val entry = tariff.find(question.approval.code)
    if (entry != null && question.on < entry.source.fetchedOn) return Answer.Refused(tooEarly(question, entry))
    val assessed = assess(question.invoice, mapOf(1 to question.approval), { entry }, question.on)
    return Answer.Explained(explanation(question, entry, assessed))
}

/** A word that is left out could make the amount wrong: 8 000 comes as value=8 and 000. */
private fun typed(words: List<String>): Map<String, String> {
    val unknown = words.filter { it.substringBefore('=', missingDelimiterValue = "") !in NAMES }
    require(unknown.isEmpty()) { "'${unknown.joinToString(" ")}' is not understood. Write every value without spaces." }
    val typed = words.associate { it.substringBefore('=') to it.substringAfter('=') }
    require(typed.size == words.size) { "a name comes twice in '${words.joinToString(" ")}'" }
    return typed
}

private fun question(typed: Map<String, String>): Question {
    fun word(name: String) = typed[name].orEmpty()

    val documents = word("docs").split(",").filter { it.isNotEmpty() }.map(::DocumentCode).toSet()
    val approval = Approval(CommodityCode(word("code")), documents, "whoever runs make explain")
    val line = InvoiceLine(1, "goods", pence(word("value")), Origin(word("origin")))
    return Question(Invoice("explain", listOf(line), Pence(0), Pence(0)), approval, day(word("on")))
}

/** Whole pounds, or pounds and two digits for the pennies: 8.000 can mean 8 or 8,000, so it is not understood. */
private fun pence(pounds: String): Pence {
    val amount = pounds.takeIf(AMOUNT::matches)?.let(::BigDecimal)
    require(amount != null && amount <= MAX_POUNDS) {
        "'$pounds' is not an amount like 8000 or 8000.50, of at most $MAX_POUNDS pounds"
    }
    return Pence(amount.movePointRight(2).longValueExact())
}
