package dev.docket.service.explain

import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.Step
import dev.docket.domain.money.Pence
import dev.docket.domain.money.plus
import dev.docket.domain.tariff.TariffEntry
import java.util.Locale

private const val LICENCE =
    "Contains public sector information licensed under the Open Government Licence v3.0."

/** The parts of the answer, with an empty line between them. A part that has nothing to say is left out. */
internal fun explanation(question: Question, entry: TariffEntry?, assessed: Assessed): String {
    val parts = when (assessed) {
        is Assessed.Done -> assessed.assessment.lines.flatMap { listOf(amounts(it), notClaimed(it)) }

        is Assessed.Unclear -> listOf(
            "A person must decide first:\n" + assessed.reasons.joinToString("\n") { "- " + it.inEnglish(question) },
        )

        is Assessed.CodesMissing -> error("the only line has a code")
    }
    val source = entry?.let { "Tariff: ${it.source.url}, fetched on ${it.source.fetchedOn}\n$LICENCE" }
    return (listOf(goods(question, entry)) + parts + source).filterNotNull().joinToString("\n\n")
}

private fun goods(question: Question, entry: TariffEntry?): String {
    val line = question.invoice.lines.single()
    val code = question.approval.code.digits
    val documents = question.approval.documents
    return listOfNotNull(
        if (entry == null) code else "$code: ${entry.description}",
        "Goods worth ${line.value.inPounds()} from ${line.origin.country}, on ${question.on}",
        if (documents.isEmpty()) null else "Documents named: ${documents.joinToString { it.text }}",
    ).joinToString("\n")
}

private fun amounts(line: LineAssessment): String =
    (line.steps.map(::row) + total(line.duty + line.vat)).joinToString("\n")

private fun row(step: Step): String = "${total(step.amount, step.label)}  ${step.because}"

private fun total(amount: Pence, label: String = "Duty and VAT together"): String =
    label.padEnd(32) + amount.inPounds().padStart(14)

private fun notClaimed(line: LineAssessment): String? {
    if (line.reliefsNotClaimed.isEmpty()) return null
    return "Not claimed, because only a person can say that it applies:\n" +
        line.reliefsNotClaimed.joinToString("\n") { "- $it" }
}

private fun Reason.inEnglish(question: Question): String = when (this) {
    is Reason.CodeNotFound ->
        "There is no tariff file for this code. To fetch one: make record CODE=${question.approval.code.digits}"

    is Reason.NotDeclarable -> "This is a heading, which is a group of codes. A declaration needs one of its codes."

    is Reason.NoSingleBaseDuty -> "$found base duties count for this origin and day, but it must be exactly one."

    is Reason.NoSingleVat -> "$found standard VAT rates count for this origin and day, but it must be exactly one."

    is Reason.DutyNotInPercent -> "The duty is $text. Only a percentage can be calculated."

    is Reason.DocumentMissing -> {
        val codes = oneOf.map { it.text }.sorted().joinToString()
        "$measure: name one of the documents $codes. Each is a legal statement."
    }

    is Reason.AmountTooLarge -> "$label: more than £10,000,000.00."

    is Reason.UnknownMeasure -> "$description (type $typeId) counts for these goods, and there is no rule for it."
}

private fun Pence.inPounds(): String = "£%,d.%02d".format(Locale.UK, value / 100, value % 100)
