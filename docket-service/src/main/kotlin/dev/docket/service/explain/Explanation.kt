package dev.docket.service.explain

import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.domain.money.Pence
import dev.docket.domain.money.plus
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.TariffEntry
import java.time.LocalDate
import java.util.Locale

private const val NOT_CLAIMED = "Not claimed, because only a person can say that it applies:"
private const val LICENCE =
    "Contains public sector information licensed under the Open Government Licence v3.0."

/** The parts of the answer, with an empty line between them. */
internal fun explanation(question: Question, entry: TariffEntry?, assessed: Assessed): String = buildList {
    add(goods(question, entry))
    val fetchedOn = entry?.source?.fetchedOn
    if (fetchedOn != null && question.on > fetchedOn) add("Warning: ${oldTariffWarning(fetchedOn)}")
    when (assessed) {
        is Assessed.Done -> assessed.assessment.lines.forEach { line ->
            add(amounts(line))
            if (line.reliefsNotClaimed.isNotEmpty()) add(list(NOT_CLAIMED, line.reliefsNotClaimed))
        }

        is Assessed.Unclear -> add(list("A person must decide first:", assessed.reasons.map { it.withHint(question) }))

        is Assessed.CodesMissing -> error("the only line has a code")
    }
    if (entry != null) add("Tariff: ${entry.source.url}, fetched on ${entry.source.fetchedOn}\n$LICENCE")
}.joinToString("\n\n")

/** A file has the measures of the day on which it was fetched, so for an earlier day some can be missing. */
internal fun tooEarly(question: Question, entry: TariffEntry): String {
    val fetchedOn = entry.source.fetchedOn
    return "There is no answer for ${question.on}. ${endedMeasuresAreMissing(entry.code, fetchedOn)} " +
        "Ask for $fetchedOn or a later day."
}

internal fun endedMeasuresAreMissing(code: CommodityCode, fetchedOn: LocalDate): String =
    "The tariff file of ${code.digits} was fetched on $fetchedOn, and measures that ended before then are not in it."

internal fun oldTariffWarning(fetchedOn: LocalDate): String =
    "the tariff may have changed since it was fetched on $fetchedOn, so this answer can be wrong."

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

private fun amounts(line: LineAssessment): String {
    val steps = line.steps.map { "${amount(it.label, it.amount)}  ${it.because}" }
    return (steps + amount("Duty and VAT together", line.duty + line.vat)).joinToString("\n")
}

private fun amount(label: String, amount: Pence): String = label.padEnd(32) + amount.inPounds().padStart(14)

private fun list(title: String, points: List<String>): String = points.joinToString("\n- ", prefix = "$title\n- ")

/** Only somebody with this folder can fetch a file. */
private fun Reason.withHint(question: Question): String {
    val text = inEnglish()
    if (this !is Reason.CodeNotFound) return text
    return "$text To fetch one: make record CODE=${question.approval.code.digits}"
}

internal fun Reason.inEnglish(): String = when (this) {
    is Reason.CodeNotFound -> "There is no tariff file for this code."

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

internal fun Pence.inPounds(): String = "£%,d.%02d".format(Locale.UK, value / 100, value % 100)
