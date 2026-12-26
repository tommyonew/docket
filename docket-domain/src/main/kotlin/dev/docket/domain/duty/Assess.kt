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
    val transport = invoice.transportToBorder.splitBy(values)
    val costs = invoice.costsAfterBorder.splitBy(values)
    val results = invoice.lines.mapIndexed { index, line ->
        val finding = lookUp(line, approvals.getValue(line.number), tariff, on)
        calculate(line, finding, transport[index], costs[index])
    }
    val lines = results.mapNotNull { it.amounts }
    val reasons = results.flatMap { it.reasons } + listOfNotNull(totalTooLarge(lines))
    // Counting the lines too, so that one without amounts can never be left out in silence.
    if (reasons.isNotEmpty() || lines.size < results.size) return Assessed.Unclear(reasons.distinct())
    return Assessed.Done(Assessment(on, lines))
}

/** One line as far as it got: every reason that was found, and the amounts if they could be calculated. */
private class LineResult(val reasons: List<Reason>, val amounts: LineAssessment?)

/** What the tariff says about one line. There are [rates] when exactly one duty and one VAT rate count. */
private class Finding(val reasons: List<Reason>, val rates: Rates?)

private class Rates(val entry: TariffEntry, val duty: Rate, val vat: Rate, val notClaimed: List<String>)

private fun lookUp(line: InvoiceLine, approval: Approval, tariff: Tariff, on: LocalDate): Finding {
    val entry = tariff.find(approval.code) ?: return Finding(listOf(Reason.CodeNotFound(line.number)), null)
    if (!entry.declarable) return Finding(listOf(Reason.NotDeclarable(line.number)), null)

    val counting = entry.measures.filter { it.info.counts(line.origin, on) }
    val baseDuties = counting.filterIsInstance<Measure.BaseDuty>()
    val standardVats = counting.filterIsInstance<Measure.Vat>().filter { it.additionalCode == null }
    val reasons = buildList {
        if (baseDuties.size != 1) add(Reason.NoSingleBaseDuty(line.number, baseDuties.size))
        if (standardVats.size != 1) add(Reason.NoSingleVat(line.number, standardVats.size))
        counting.forEach { addAll(it.reasons(line.number, approval.documents)) }
    }
    val duty = baseDuties.singleOrNull()?.duty
    val vat = standardVats.singleOrNull()
    if (duty !is DutyAmount.Percent || vat == null) return Finding(reasons, null)
    return Finding(reasons, Rates(entry, duty.rate, vat.rate, counting.mapNotNull { it.notClaimed() }))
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

/** Stops at the first amount that passes the limit. The customs value needs no rates, so it is always checked. */
private fun calculate(line: InvoiceLine, finding: Finding, transport: Pence, costs: Pence): LineResult {
    fun tooLarge(on: Int?, label: String) = LineResult(finding.reasons + Reason.AmountTooLarge(on, label), null)

    val customsValue = line.value.plusOrNull(transport) ?: return tooLarge(line.number, CUSTOMS_VALUE)
    val rates = finding.rates ?: return LineResult(finding.reasons, null)
    val duty = customsValue.timesOrNull(rates.duty) ?: return tooLarge(line.number, VAT_VALUE)
    val vatValue = customsValue.plusOrNull(duty)?.plusOrNull(costs) ?: return tooLarge(line.number, VAT_VALUE)
    val vat = vatValue.timesOrNull(rates.vat) ?: return tooLarge(null, TOTAL)
    val steps = listOf(
        Step("Value", line.value, "from the invoice"),
        Step("Share of transport", transport, "transport to the border, split over the lines by their value"),
        Step(CUSTOMS_VALUE, customsValue, "value + share of transport"),
        Step("Duty", duty, "${rates.duty.inPercent()} of the customs value, $ROUNDED"),
        Step("Share of costs after the border", costs, "costs after the border, split in the same way"),
        Step(VAT_VALUE, vatValue, "customs value + duty + share of costs after the border"),
        Step("VAT", vat, "${rates.vat.inPercent()} of the VAT value, $ROUNDED"),
    )
    val amounts = LineAssessment(
        line = line.number,
        code = rates.entry.code,
        customsValue = customsValue,
        duty = duty,
        vatValue = vatValue,
        vat = vat,
        steps = steps,
        reliefsNotClaimed = rates.notClaimed,
        source = rates.entry.source,
    )
    return LineResult(finding.reasons, amounts)
}

/** Lines without amounts could only add to the total. So if the others pass the limit, all of them together do. */
private fun totalTooLarge(lines: List<LineAssessment>): Reason.AmountTooLarge? {
    val total = lines.flatMap { listOf(it.duty, it.vat) }
        .fold<Pence, Pence?>(Pence(0)) { sum, amount -> sum?.plusOrNull(amount) }
    return if (total == null) Reason.AmountTooLarge(null, TOTAL) else null
}

/** 65_000 parts of a million are 6.5%. */
private fun Rate.inPercent(): String = BigDecimal.valueOf(perMillion, 4).stripTrailingZeros().toPlainString() + "%"
