package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.Area
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.ConditionGroup
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.MeasureInfo
import dev.docket.domain.tariff.Origin
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import dev.docket.domain.tariff.TariffSource
import java.time.LocalDate

/** The invented tariff of SPEC.md 3.4, and short ways to change one thing in it. */
internal val DAY: LocalDate = LocalDate.of(2026, 12, 26)
internal val US = Origin("US")
internal val NORWAY = Origin("NO")
internal val CODE_A = CommodityCode("1111111111")
internal val CODE_B = CommodityCode("2222222222")
internal val Y053 = DocumentCode("Y053")
internal val WORLD = Area("1011", setOf(US, NORWAY), emptySet())

/** Every code has a source of its own, saved some days before the assessment. */
internal fun sourceOf(code: CommodityCode) =
    TariffSource("invented/${code.digits}", DAY.minusDays(3), code.digits.repeat(6) + "0000")

internal fun info(
    typeId: String,
    description: String = "measure $typeId",
    area: Area = WORLD,
    from: LocalDate = DAY.minusYears(1),
    until: LocalDate? = null,
) = MeasureInfo(1, typeId, description, area, from, until)

internal fun baseDuty(perMillion: Long, info: MeasureInfo = info("103")) =
    Measure.BaseDuty(info, DutyAmount.Percent(Rate(perMillion)))

internal fun dutyByWeight(text: String = "5 GBP / kg") = Measure.BaseDuty(info("103"), DutyAmount.Other(text))

internal fun vat(perMillion: Long, additionalCode: String? = null, info: MeasureInfo = info("305")) =
    Measure.Vat(info, Rate(perMillion), additionalCode)

internal fun control(vararg accepted: Set<DocumentCode>, info: MeasureInfo = info("724")) =
    Measure.Control(info, accepted.mapIndexed { index, codes -> ConditionGroup("$index", codes) })

internal fun entry(code: CommodityCode, vararg measures: Measure, declarable: Boolean = true) =
    TariffEntry(code, "invented goods", declarable, measures.toList(), sourceOf(code))

internal fun tariff(vararg entries: TariffEntry) = Tariff { code -> entries.find { it.code == code } }

internal val exampleA = entry(CODE_A, baseDuty(60_000), vat(200_000), control(setOf(Y053)))
internal val exampleB = entry(CODE_B, baseDuty(120_000), vat(200_000))

internal fun line(number: Int, pence: Long, origin: Origin = US) =
    InvoiceLine(number, "goods $number", Pence(pence), origin)

internal fun invoice(vararg lines: InvoiceLine, transport: Long = 0, costs: Long = 0) =
    Invoice("INV-1", lines.toList(), Pence(transport), Pence(costs))

internal fun approval(code: CommodityCode, documents: Set<DocumentCode> = emptySet()) =
    Approval(code, documents, "Alex Example")
