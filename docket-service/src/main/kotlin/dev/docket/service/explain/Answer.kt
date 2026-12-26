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

/** Explains the duty on one line of goods. Every word has the form name=value. */
internal fun answer(words: List<String>, tariff: Tariff): Answer {
    val typed = words.associate { it.substringBefore('=') to it.substringAfter('=') }
    val question = try {
        question(typed)
    } catch (wrong: IllegalArgumentException) {
        return Answer.NotUnderstood(wrong.message.orEmpty())
    }
    val assessed = assess(question.invoice, mapOf(1 to question.approval), tariff, question.on)
    return Answer.Explained(explanation(question, tariff.find(question.approval.code), assessed))
}

private fun question(typed: Map<String, String>): Question {
    fun word(name: String) = typed[name].orEmpty()

    val documents = word("docs").split(",").filter { it.isNotEmpty() }.map(::DocumentCode).toSet()
    val approval = Approval(CommodityCode(word("code")), documents, "whoever runs make explain")
    val line = InvoiceLine(1, "goods", pence(word("value")), Origin(word("origin")))
    return Question(Invoice("explain", listOf(line), Pence(0), Pence(0)), approval, day(word("on")))
}

private fun pence(pounds: String): Pence = try {
    Pence(BigDecimal(pounds).movePointRight(2).longValueExact())
} catch (wrong: ArithmeticException) {
    throw IllegalArgumentException("'$pounds' is not an amount in whole pennies, or it is too large", wrong)
} catch (wrong: NumberFormatException) {
    throw IllegalArgumentException("'$pounds' is not an amount in pounds like 8000 or 8000.50", wrong)
}
