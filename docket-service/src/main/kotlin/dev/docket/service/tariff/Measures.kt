package dev.docket.service.tariff

import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.Area
import dev.docket.domain.tariff.ConditionGroup
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import dev.docket.domain.tariff.MeasureInfo
import dev.docket.domain.tariff.Origin
import java.math.BigDecimal

private const val THIRD_COUNTRY_DUTY = "103"
private const val VALUE_ADDED_TAX = "305"

/** Suspensions for ships and for aircraft, tariff preferences, and quotas with a preference. */
private val RELIEFS = setOf("117", "119", "142", "143")
private const val CONTROLS = "B"

private const val IMPORT_ALLOWED = "26"
private const val IMPORT_NOT_ALLOWED = "06"

private val COUNTRY = Regex("[A-Z]{2}")

/** The table of SPEC.md 3.3. Whatever it does not name becomes [Measure.Unknown], so that a person decides. */
internal fun SavedMeasure.toMeasure(areas: Map<String, List<String>>): Measure {
    val covered = Area(area, countries(area, areas), excluded.flatMap { countries(it, areas) }.toSet())
    val info = MeasureInfo(id, typeId, description, covered, day(from), until?.let(::day))
    return when {
        typeId in RELIEFS -> Measure.Relief(info, dutyAmount())
        typeId == VALUE_ADDED_TAX -> vat(info)
        additionalCode != null -> Measure.Unknown(info, "only with the additional code ${additionalCode.code}")
        typeId == THIRD_COUNTRY_DUTY -> baseDuty(info)
        series == CONTROLS -> control(info)
        else -> Measure.Unknown(info, "no rule for type $typeId")
    }
}

private fun countries(area: String, areas: Map<String, List<String>>): Set<Origin> {
    if (COUNTRY.matches(area)) return setOf(Origin(area))
    val members = areas[area].orEmpty()
    // An area that covers nobody would make its measure disappear.
    require(members.isNotEmpty()) { "the file does not say which countries are in the area $area" }
    return members.map(::Origin).toSet()
}

private fun SavedMeasure.baseDuty(info: MeasureInfo): Measure =
    if (conditions.isEmpty()) Measure.BaseDuty(info, dutyAmount()) else Measure.Unknown(info, "a duty with a condition")

private fun SavedMeasure.vat(info: MeasureInfo): Measure {
    if (conditions.isNotEmpty()) return Measure.Unknown(info, "a VAT rate with a condition")
    return when (val amount = dutyAmount()) {
        is DutyAmount.Percent -> {
            val named = if (additionalCode == null) info else info.copy(description = additionalCode.description)
            Measure.Vat(named, amount.rate, additionalCode?.code)
        }

        is DutyAmount.Other -> Measure.Unknown(info, "VAT of ${amount.text}")
    }
}

private fun SavedMeasure.dutyAmount(): DutyAmount {
    val percent = components.singleOrNull()?.percentOrNull()
    return if (percent == null) DutyAmount.Other(duty) else DutyAmount.Percent(rate(percent))
}

private fun SavedComponent.percentOrNull(): String? =
    amount.takeIf { expression == "01" && money == null && unit == null && qualifier == null }

/** 6.0 percent are 60_000 parts of a million. Trap T5: the way there is exact, or there is no rate. */
private fun rate(percent: String): Rate = try {
    Rate(BigDecimal(percent).movePointRight(4).longValueExact())
} catch (inexact: ArithmeticException) {
    throw IllegalArgumentException("a rate of $percent % has more than 4 decimals or is too large", inexact)
}

private fun SavedMeasure.control(info: MeasureInfo): Measure {
    val why = conditions.firstNotNullOfOrNull { it.whyUnknown() }
    if (why != null) return Measure.Unknown(info, why)
    if (conditions.isEmpty()) return Measure.Unknown(info, "a control with no condition")

    val accepted = conditions.groupBy({ it.code }, { it.document })
        .mapValues { (_, documents) -> documents.filterNotNull().map(::DocumentCode).toSet() }
    val closed = accepted.entries.find { it.value.isEmpty() }
    if (closed != null) return Measure.Unknown(info, "no document is accepted for the condition ${closed.key}")
    return Measure.Control(info, accepted.map { (code, documents) -> ConditionGroup(code, documents) })
}

/** Known are only the document that opens the way, and the refusal without one. */
private fun SavedCondition.whyUnknown(): String? = when {
    amount != null -> "the condition $code depends on an amount"
    action == IMPORT_ALLOWED && document != null -> null
    action == IMPORT_NOT_ALLOWED && document == null -> null
    else -> "no rule for the action $action with ${document ?: "no document"}"
}
