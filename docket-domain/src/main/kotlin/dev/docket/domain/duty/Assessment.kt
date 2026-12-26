package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import dev.docket.domain.money.plus
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.TariffSource
import java.time.LocalDate

/** One amount on the way to the duty and the VAT, and where it comes from. */
public data class Step(val label: String, val amount: Pence, val because: String)

public data class LineAssessment(
    val line: Int,
    val code: CommodityCode,
    val customsValue: Pence,
    val duty: Pence,
    val vatValue: Pence,
    val vat: Pence,
    val steps: List<Step>,
    val reliefsNotClaimed: List<String>,
    val source: TariffSource,
)

public data class Assessment(val on: LocalDate, val lines: List<LineAssessment>) {
    public val duty: Pence = lines.fold(Pence(0)) { sum, line -> sum + line.duty }
    public val vat: Pence = lines.fold(Pence(0)) { sum, line -> sum + line.vat }
    public val total: Pence = duty + vat
}

/** Why a person must decide. Without a [line] it is about the whole declaration. */
public sealed interface Reason {
    public val line: Int?

    public data class CodeNotFound(override val line: Int) : Reason

    public data class NotDeclarable(override val line: Int) : Reason

    public data class NoSingleBaseDuty(override val line: Int, val found: Int) : Reason

    public data class NoSingleVat(override val line: Int, val found: Int) : Reason

    public data class DutyNotInPercent(override val line: Int, val text: String) : Reason

    /** [measure] describes the control, and [oneOf] names every code that it accepts. */
    public data class DocumentMissing(override val line: Int, val measure: String, val oneOf: Set<DocumentCode>) :
        Reason

    /** More than 10 million pounds. [label] names the step, or the total of duty and VAT over all lines. */
    public data class AmountTooLarge(override val line: Int?, val label: String) : Reason

    public data class UnknownMeasure(override val line: Int, val typeId: String, val description: String) : Reason
}

public sealed interface Assessed {
    public data class CodesMissing(val lines: List<Int>) : Assessed

    public data class Done(val assessment: Assessment) : Assessed

    public data class Unclear(val reasons: List<Reason>) : Assessed {
        init {
            require(reasons.isNotEmpty()) { "a person needs at least one reason" }
        }
    }
}
