package dev.docket.service.store

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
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
import io.kotest.matchers.types.shouldBeInstanceOf
import java.time.Instant
import java.time.LocalDate

/** The two lines of SPEC.md 3.4 with an invented tariff: £3,031.20 of duty and VAT together. */
internal val DAY: LocalDate = LocalDate.of(2026, 12, 27)
internal val NOW: Instant = Instant.parse("2026-12-27T10:00:00Z")
internal val TOTAL = Pence(303_120)
internal val ALEX = Person("Alex Example")
internal val MRN = Mrn("26GB00000000000009")
internal val PROBLEMS = listOf("The importer is not known.", "Line 2 has no weight.")

private val US = Origin("US")
internal val INVOICE = Invoice(
    reference = "INV-7",
    lines = listOf(
        InvoiceLine(1, "aluminium tubes", Pence(800_000), US),
        InvoiceLine(2, "coated garments", Pence(200_000), US),
    ),
    transportToBorder = Pence(50_000),
    costsAfterBorder = Pence(12_000),
)

internal val TUBES = CommodityCode("7612100000")
internal val GARMENTS = CommodityCode("6113009000")
internal val Y053 = DocumentCode("Y053")
internal val APPROVE_TUBES = Approval(TUBES, setOf(Y053), "Alex Example")
internal val APPROVE_GARMENTS = Approval(GARMENTS, emptySet(), "Kim Sample")

internal val TARIFF = Tariff { code ->
    when (code) {
        TUBES -> entry(
            code,
            duty(60_000),
            Measure.Control(info("724"), listOf(ConditionGroup("A", setOf(Y053)))),
            Measure.Relief(info("117"), DutyAmount.Percent(Rate(0))),
        )

        GARMENTS -> entry(code, duty(120_000))

        else -> null
    }
}

private fun duty(perMillion: Long) = Measure.BaseDuty(info("103"), DutyAmount.Percent(Rate(perMillion)))

private fun info(typeId: String) =
    MeasureInfo(1, typeId, "measure $typeId", Area("1011", setOf(US), emptySet()), DAY.minusYears(1), null)

private fun entry(code: CommodityCode, vararg measures: Measure) = TariffEntry(
    code = code,
    description = "invented goods",
    declarable = true,
    measures = measures.toList() + Measure.Vat(info("305"), Rate(200_000), additionalCode = null),
    source = TariffSource("invented/${code.digits}", DAY.minusDays(1), "abc"),
)

/** At least one declaration of each state, made with the moves of the domain. */
internal class EachState(id: DeclarationId) {
    val draft: Open = newDraft(id, INVOICE)
    val halfApproved: Open = draft.approve(2, APPROVE_GARMENTS, TARIFF, DAY)
    val needsBroker: Open = halfApproved.approve(1, Approval(TUBES, emptySet(), "Alex Example"), TARIFF, DAY)
    val ready: Ready = halfApproved.approve(1, APPROVE_TUBES, TARIFF, DAY).shouldBeInstanceOf<Ready>()
    val filing: Filing = ready.file(NOW)
    val accepted: Accepted = filing.accept(MRN, NOW.plusSeconds(60))
    val released: Released = accepted.release(NOW.plusSeconds(120))
    val refused: Refused = filing.refuse(PROBLEMS)

    val all: List<Declaration> = listOf(
        draft,
        halfApproved,
        needsBroker,
        ready,
        filing,
        accepted,
        released,
        refused,
    )
}
