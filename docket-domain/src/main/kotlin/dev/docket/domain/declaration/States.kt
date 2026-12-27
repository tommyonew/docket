package dev.docket.domain.declaration

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.assess
import dev.docket.domain.tariff.Tariff
import java.time.Instant
import java.time.LocalDate

/**
 * One invoice on its way through customs. Each state has only the moves that it allows, and other modules cannot call
 * its constructor. So a wrong move does not compile. The database needs one other way in, [toDeclaration], which
 * refuses a row that does not fit its state.
 */
public sealed interface Declaration {
    public val id: DeclarationId
    public val invoice: Invoice

    /** By the number of the line. The documents in it are legal statements, so they are kept after filing too. */
    public val approvals: Map<Int, Approval>
}

/** The codes can still change. */
public sealed interface Open : Declaration {
    /** Replaces what was decided for this line before, and always assesses the whole invoice again. */
    public fun approve(line: Int, approval: Approval, tariff: Tariff, on: LocalDate): Open {
        require(invoice.lines.any { it.number == line }) { "line $line is not on the invoice" }
        val all = (approvals + (line to approval)).frozen()
        return when (val assessed = assess(invoice, all, tariff, on)) {
            is Assessed.CodesMissing -> Draft(id, invoice, all)
            is Assessed.Unclear -> NeedsBroker(id, invoice, all, assessed.reasons.frozenReasons())
            is Assessed.Done -> Ready(id, invoice, all, assessed.assessment.frozen())
        }
    }
}

/** At least one line has no code yet. */
public data class Draft internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
) : Open

/** Every line has a code, but a person must decide something before there is an amount. */
public data class NeedsBroker internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    val reasons: List<Reason>,
) : Open

public data class Ready internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    val assessment: Assessment,
) : Open {
    /** No move after this one changes the invoice, the codes or the amounts. */
    public fun file(at: Instant): Filing = Filing(id, invoice, approvals, assessment, filedAt = at)
}

/** Filed. From here on only the office moves it. */
public sealed interface Sent : Declaration {
    public val assessment: Assessment
    public val filedAt: Instant
    public val lrn: Lrn get() = Lrn(id)
}

/** The office has not decided yet, and may not even have it yet. */
public data class Filing internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    override val assessment: Assessment,
    override val filedAt: Instant,
) : Sent {
    public fun accept(mrn: Mrn, at: Instant): Accepted =
        Accepted(id, invoice, approvals, assessment, filedAt, mrn, acceptedAt = at)

    public fun refuse(problems: List<String>): Refused =
        Refused(id, invoice, approvals, assessment, filedAt, problems.frozen())
}

public data class Accepted internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    override val assessment: Assessment,
    override val filedAt: Instant,
    val mrn: Mrn,
    val acceptedAt: Instant,
) : Sent {
    public fun release(at: Instant): Released =
        Released(id, invoice, approvals, assessment, filedAt, mrn, acceptedAt, releasedAt = at)
}

/** The end: the goods may enter the country. */
public data class Released internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    override val assessment: Assessment,
    override val filedAt: Instant,
    val mrn: Mrn,
    val acceptedAt: Instant,
    val releasedAt: Instant,
) : Sent

/** The other end. [problems] are the words of the office, and it may give none. */
public data class Refused internal constructor(
    override val id: DeclarationId,
    override val invoice: Invoice,
    override val approvals: Map<Int, Approval>,
    override val assessment: Assessment,
    override val filedAt: Instant,
    val problems: List<String>,
) : Sent

public fun newDraft(id: DeclarationId, invoice: Invoice): Draft = Draft(id, invoice.frozen(), emptyMap())
