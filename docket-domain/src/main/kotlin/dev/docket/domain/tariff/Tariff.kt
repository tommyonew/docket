package dev.docket.domain.tariff

import dev.docket.domain.money.Rate
import java.time.LocalDate

private val tenDigits = Regex("[0-9]{10}")
private val twoCapitals = Regex("[A-Z]{2}")
private val fourCapitalsOrDigits = Regex("[A-Z0-9]{4}")

/** Exactly 10 digits. */
@JvmInline
public value class CommodityCode(public val digits: String) {
    init {
        require(tenDigits.matches(digits)) { "a commodity code has 10 digits, not '$digits'" }
    }
}

/** A country as two capital letters. */
@JvmInline
public value class Origin(public val country: String) {
    init {
        require(twoCapitals.matches(country)) { "an origin has two capital letters, not '$country'" }
    }
}

/** Four capital letters or digits, for example Y053. */
@JvmInline
public value class DocumentCode(public val text: String) {
    init {
        require(fourCapitalsOrDigits.matches(text)) { "a document code has 4 capital letters or digits, not '$text'" }
    }
}

public sealed interface DutyAmount {
    public data class Percent(val rate: Rate) : DutyAmount

    /** Anything else, for example "92.00 GBP / 100 kg". */
    public data class Other(val text: String) : DutyAmount
}

public data class Area(val id: String, val members: Set<Origin>, val excluded: Set<Origin>) {
    public fun covers(origin: Origin): Boolean = origin in members && origin !in excluded
}

/** One group of an import control. The importer must name one of the accepted codes. */
public data class ConditionGroup(val code: String, val accepted: Set<DocumentCode>) {
    init {
        require(accepted.isNotEmpty()) { "condition group $code accepts no document" }
    }
}

/** Both days are included. Without [until] the measure has no end yet. */
public data class MeasureInfo(
    val id: Long,
    val typeId: String,
    val description: String,
    val area: Area,
    val from: LocalDate,
    val until: LocalDate?,
)

public sealed interface Measure {
    public val info: MeasureInfo

    public data class BaseDuty(override val info: MeasureInfo, val duty: DutyAmount) : Measure

    public data class Vat(override val info: MeasureInfo, val rate: Rate, val additionalCode: String?) : Measure

    public data class Relief(override val info: MeasureInfo, val duty: DutyAmount) : Measure

    /** A control without a condition would let everything through, so the reader makes it [Unknown]. */
    public data class Control(override val info: MeasureInfo, val groups: List<ConditionGroup>) : Measure {
        init {
            require(groups.isNotEmpty()) { "control ${info.id} has no condition" }
        }
    }

    public data class Unknown(override val info: MeasureInfo, val why: String) : Measure
}

public data class TariffSource(val url: String, val fetchedOn: LocalDate, val sha256: String)

public data class TariffEntry(
    val code: CommodityCode,
    val description: String,
    val declarable: Boolean,
    val measures: List<Measure>,
    val source: TariffSource,
)

public fun interface Tariff {
    public fun find(code: CommodityCode): TariffEntry?
}
