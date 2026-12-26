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
}

/** One line of goods, and the day for which the tariff is asked. */
internal class Question(val invoice: Invoice, val approval: Approval, val on: LocalDate)

private val NAMES = setOf("code", "origin", "value", "docs", "on")

/** Explains the duty on one line of goods. Every word has the form name=value. */
internal fun answer(words: List<String>, tariff: Tariff): Answer {
    val question = try {
        question(typed(words))
    } catch (wrong: IllegalArgumentException) {
        return Answer.NotUnderstood(wrong.message.orEmpty())
    }
    val entry = tariff.find(question.approval.code)
    val assessed = assess(question.invoice, mapOf(1 to question.approval), { entry }, question.on)
    return Answer.Explained(explanation(question, entry, assessed))
}

/** A word that is left out could make the amount wrong: 8 000 comes as value=8 and 000. */
private fun typed(words: List<String>): Map<String, String> {
    val typed = mutableMapOf<String, String>()
    words.forEach { word ->
        val name = word.substringBefore('=', missingDelimiterValue = "")
        require(name in NAMES) { "'$word' is not understood. Write every value without spaces." }
        require(typed.put(name, word.substringAfter('=')) == null) { "'$word' is the second value for $name" }
    }
    return typed
}

private fun question(typed: Map<String, String>): Question {
    fun word(name: String) = typed[name].orEmpty()

    val documents = word("docs").split(",").filter { it.isNotEmpty() }.map(::DocumentCode).toSet()
    val approval = Approval(CommodityCode(word("code")), documents, "whoever runs make explain")
    val line = InvoiceLine(1, "goods", pence(word("value")), Origin(word("origin")))
    return Question(Invoice("explain", listOf(line), Pence(0), Pence(0)), approval, day(word("on")))
}

private fun pence(pounds: String): Pence {
    val why = "'$pounds' is not an amount like 8000 or 8000.50, of at most 10 million pounds"
    return try {
        Pence(BigDecimal(pounds).movePointRight(2).longValueExact())
    } catch (inexact: ArithmeticException) {
        throw IllegalArgumentException(why, inexact)
    } catch (wrong: IllegalArgumentException) {
        throw IllegalArgumentException(why, wrong)
    }
}
