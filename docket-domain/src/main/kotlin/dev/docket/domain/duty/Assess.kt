package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import dev.docket.domain.money.Rate
import dev.docket.domain.money.plusOrNull
import dev.docket.domain.money.splitBy
import dev.docket.domain.money.timesOrNull
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.MeasureInfo
import dev.docket.domain.tariff.Origin
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import java.math.BigDecimal
import java.time.LocalDate

private const val CUSTOMS_VALUE = "Customs value"
private const val VAT_VALUE = "VAT value"
private const val TOTAL = "Total"

/** Rules D1 to D13 of the spec: an assessment, or everything that a person must decide first. */
public fun assess(invoice: Invoice, approvals: Map<Int, Approval>, tariff: Tariff, on: LocalDate): Assessed {
    val withoutCode = invoice.lines.map { it.number }.filter { it !in approvals }
    if (withoutCode.isNotEmpty()) return Assessed.CodesMissing(withoutCode)

    val values = invoice.lines.map { it.value }
    val shares = invoice.transportToBorder.splitBy(values).zip(invoice.costsAfterBorder.splitBy(values), ::Shares)
    val results = invoice.lines.zip(shares) { line, share ->
        calculate(line, lookUp(line, approvals.getValue(line.number), tariff, on), share)
    }
    val lines = results.mapNotNull { it.amounts }
    val reasons = results.flatMap { it.reasons } + listOfNotNull(totalTooLarge(results))
    // Counting the lines too, so that one without amounts can never be left out in silence.
    if (reasons.isNotEmpty() || lines.size < results.size) return Assessed.Unclear(reasons.distinct())
    return Assessed.Done(Assessment(on, lines))
}

/** What one line carries of the two costs of the whole invoice. */
private class Shares(val transport: Pence, val costs: Pence)

/** What the tariff says about one line. Without [rates] there is no entry to calculate with. */
private class Finding(val reasons: List<Reason>, val rates: Rates?)

/** A rate is missing when not exactly one of its kind counts. Then a person decides, and nothing is guessed. */
private class Rates(val entry: TariffEntry, val duty: Rate?, val vat: Rate?, val notClaimed: List<String>)

/** [owed] is the duty and the VAT as far as they are known, or null when they alone pass the limit. */
private class LineResult(val reasons: List<Reason>, val owed: Pence?, val amounts: LineAssessment?)

private fun lookUp(line: InvoiceLine, approval: Approval, tariff: Tariff, on: LocalDate): Finding {
    val asked = approval.code
    val entry = tariff.find(asked) ?: return Finding(listOf(Reason.CodeNotFound(line.number)), null)
    check(entry.code == asked) { "the tariff was asked for ${asked.digits} and answered with ${entry.code.digits}" }
    if (!entry.declarable) return Finding(listOf(Reason.NotDeclarable(line.number)), null)

    val counting = entry.measures.filter { it.info.counts(line.origin, on) }
    val baseDuties = counting.filterIsInstance<Measure.BaseDuty>()
    val standardVats = counting.filterIsInstance<Measure.Vat>().filter { it.additionalCode == null }
    val reasons = buildList {
        if (baseDuties.size != 1) add(Reason.NoSingleBaseDuty(line.number, baseDuties.size))
        if (standardVats.size != 1) add(Reason.NoSingleVat(line.number, standardVats.size))
        addAll(counting.flatMap { it.reasons(line.number, approval.documents) })
    }
    val duty = baseDuties.singleOrNull()?.duty as? DutyAmount.Percent
    val vat = standardVats.singleOrNull()
    return Finding(reasons, Rates(entry, duty?.rate, vat?.rate, counting.mapNotNull { it.notClaimed() }))
}

private fun MeasureInfo.counts(origin: Origin, on: LocalDate): Boolean =
    area.covers(origin) && on >= from && (until == null || on <= until)

private fun Measure.reasons(line: Int, documents: Set<DocumentCode>): List<Reason> = when (this) {
    is Measure.BaseDuty -> when (duty) {
        is DutyAmount.Percent -> emptyList()
        is DutyAmount.Other -> listOf(Reason.DutyNotInPercent(line, duty.text))
    }

    is Measure.Control ->
        groups.filter { group -> group.accepted.none { it in documents } }
            .map { Reason.DocumentMissing(line, info.description, it.accepted) }

    is Measure.Unknown -> listOf(Reason.UnknownMeasure(line, info.typeId, info.description))

    is Measure.Vat, is Measure.Relief -> emptyList()
}

/** A possible saving that the program never takes by itself. */
private fun Measure.notClaimed(): String? = when (this) {
    is Measure.Relief -> info.description
    is Measure.Vat -> additionalCode?.let { "${info.description} ($it)" }
    is Measure.BaseDuty, is Measure.Control, is Measure.Unknown -> null
}

private const val ROUNDED = "rounded to a whole penny with half a penny up, which is a choice of this project"

/** Goes as far as the rates are known, and stops at the first amount that passes the limit. */
private fun calculate(line: InvoiceLine, finding: Finding, shares: Shares): LineResult {
    fun stop(owed: Pence?, tooLarge: String? = null): LineResult {
        val reason = tooLarge?.let { Reason.AmountTooLarge(line.number, it) }
        return LineResult(finding.reasons + listOfNotNull(reason), owed, null)
    }

    val nothingKnown = Pence(0)
    val customsValue = line.value.plusOrNull(shares.transport) ?: return stop(nothingKnown, CUSTOMS_VALUE)
    val rates = finding.rates ?: return stop(nothingKnown)
    val dutyRate = rates.duty ?: return stop(nothingKnown)
    val duty = customsValue.timesOrNull(dutyRate) ?: return stop(null, VAT_VALUE)
    val vatValue = customsValue.plusOrNull(duty)?.plusOrNull(shares.costs) ?: return stop(duty, VAT_VALUE)
    val vatRate = rates.vat ?: return stop(duty)
    val vat = vatValue.timesOrNull(vatRate) ?: return stop(null)

    val steps = listOf(
        Step("Value", line.value, "from the invoice"),
        Step("Share of transport", shares.transport, "transport to the border, split over the lines by their value"),
        Step(CUSTOMS_VALUE, customsValue, "value + share of transport"),
        Step("Duty", duty, "${dutyRate.inPercent()} of the customs value, $ROUNDED"),
        Step("Share of costs after the border", shares.costs, "costs after the border, split in the same way"),
        Step(VAT_VALUE, vatValue, "customs value + duty + share of costs after the border"),
        Step("VAT", vat, "${vatRate.inPercent()} of the VAT value, $ROUNDED"),
    )
    val amounts = LineAssessment(
        line.number, rates.entry.code, customsValue, duty, vatValue, vat, steps, rates.notClaimed, rates.entry.source,
    )
    return LineResult(finding.reasons, duty.plusOrNull(vat), amounts)
}

/** What is not known yet could only add to the total. So if the rest passes the limit, all of it does. */
private fun totalTooLarge(results: List<LineResult>): Reason.AmountTooLarge? {
    val total = results.map { it.owed }.reduce { sum, owed -> if (owed == null) null else sum?.plusOrNull(owed) }
    return if (total == null) Reason.AmountTooLarge(null, TOTAL) else null
}

/** 65_000 parts of a million are 6.5%. */
private fun Rate.inPercent(): String = BigDecimal.valueOf(perMillion, 4).stripTrailingZeros().toPlainString() + "%"
