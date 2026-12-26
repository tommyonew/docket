package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import dev.docket.domain.money.Rate
import dev.docket.domain.money.plus
import dev.docket.domain.money.splitBy
import dev.docket.domain.money.times
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.MeasureInfo
import dev.docket.domain.tariff.Origin
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import java.time.LocalDate

/** Rules D1 to D12 of the spec: an assessment, or everything that a person must decide first. */
public fun assess(invoice: Invoice, approvals: Map<Int, Approval>, tariff: Tariff, on: LocalDate): Assessed {
    val withoutCode = invoice.lines.map { it.number }.filter { it !in approvals }
    if (withoutCode.isNotEmpty()) return Assessed.CodesMissing(withoutCode)

    val findings = invoice.lines.map { lookUp(it, approvals.getValue(it.number), tariff, on) }
    val clear = findings.filterIsInstance<Finding.Clear>()
    if (clear.size < findings.size) {
        return Assessed.Unclear(findings.filterIsInstance<Finding.Unclear>().flatMap { it.reasons })
    }

    val values = invoice.lines.map { it.value }
    val transport = invoice.transportToBorder.splitBy(values)
    val costs = invoice.costsAfterBorder.splitBy(values)
    val lines = clear.mapIndexed { index, line -> line.assess(transport[index], costs[index]) }
    return Assessed.Done(Assessment(on, lines))
}

/** What the tariff says about one line. */
private sealed interface Finding {
    data class Clear(
        val line: InvoiceLine,
        val entry: TariffEntry,
        val duty: Rate,
        val vat: Rate,
        val notClaimed: List<String>,
    ) : Finding

    data class Unclear(val reasons: List<Reason>) : Finding
}

private fun lookUp(line: InvoiceLine, approval: Approval, tariff: Tariff, on: LocalDate): Finding {
    val entry = tariff.find(approval.code) ?: return Finding.Unclear(listOf(Reason.CodeNotFound(line.number)))
    if (!entry.declarable) return Finding.Unclear(listOf(Reason.NotDeclarable(line.number)))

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
    if (reasons.isNotEmpty() || duty !is DutyAmount.Percent || vat == null) return Finding.Unclear(reasons)
    return Finding.Clear(line, entry, duty.rate, vat.rate, counting.mapNotNull { it.notClaimed() })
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

private fun Finding.Clear.assess(transport: Pence, costs: Pence): LineAssessment {
    val customsValue = line.value + transport
    val dutyAmount = customsValue * duty
    val vatValue = customsValue + dutyAmount + costs
    val vatAmount = vatValue * vat
    val steps = listOf(
        Step("Value", line.value, "from the invoice"),
        Step("Share of transport", transport, "transport to the border, split over the lines by their value"),
        Step("Customs value", customsValue, "value + share of transport"),
        Step("Duty", dutyAmount, "${duty.inPercent()} of the customs value, $ROUNDED"),
        Step("Share of costs after the border", costs, "costs after the border, split in the same way"),
        Step("VAT value", vatValue, "customs value + duty + share of costs after the border"),
        Step("VAT", vatAmount, "${vat.inPercent()} of the VAT value, $ROUNDED"),
    )
    return LineAssessment(
        line = line.number,
        code = entry.code,
        customsValue = customsValue,
        duty = dutyAmount,
        vatValue = vatValue,
        vat = vatAmount,
        steps = steps,
        reliefsNotClaimed = notClaimed,
        source = entry.source,
    )
}

/** 65_000 parts of a million are 6.5%. */
private fun Rate.inPercent(): String {
    val decimals = (perMillion % 10_000).toString().padStart(4, '0').trimEnd('0')
    return "${perMillion / 10_000}" + (if (decimals.isEmpty()) "" else ".$decimals") + "%"
}
