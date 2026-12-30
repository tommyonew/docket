package dev.docket.domain.filing

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.Sent
import dev.docket.domain.filing.Notice.AcceptedNotice
import dev.docket.domain.filing.Notice.RefusedNotice
import dev.docket.domain.filing.Notice.ReleasedNotice
import java.time.Instant

/** What the office says about one declaration, some time after it got it. [at] is when it happened there. */
public sealed interface Notice {
    public val lrn: Lrn
    public val at: Instant

    public data class AcceptedNotice(override val lrn: Lrn, override val at: Instant, val mrn: Mrn) : Notice

    public data class RefusedNotice(override val lrn: Lrn, override val at: Instant, val problems: List<String>) :
        Notice

    public data class ReleasedNotice(override val lrn: Lrn, override val at: Instant, val mrn: Mrn) : Notice
}

/** What a notice does with a declaration. */
public sealed interface Decision {
    public data class Move(val next: Sent) : Decision

    /** The declaration knows it already. */
    public data object Repeated : Decision

    /** An earlier notice is still missing, so this one waits. */
    public data object TooEarly : Decision

    /** Both cannot be true, so a person must look. */
    public data class Conflict(val why: String) : Decision
}

/** The table of SPEC.md 3.6. */
public fun decide(current: Declaration, notice: Notice): Decision {
    require(notice.lrn.declaration == current.id) { "the notice is about another declaration" }
    return when (current) {
        is Open -> Decision.Conflict("it was never filed")
        is Filing -> whenFiling(current, notice)
        is Accepted -> whenAccepted(current, notice)
        is Released -> whenReleased(current, notice)
        is Refused -> whenRefused(notice)
    }
}

private fun whenFiling(current: Filing, notice: Notice): Decision = when (notice) {
    is AcceptedNotice -> Decision.Move(current.accept(notice.mrn, notice.at))
    is RefusedNotice -> Decision.Move(current.refuse(notice.problems))
    is ReleasedNotice -> Decision.TooEarly
}

private fun whenAccepted(current: Accepted, notice: Notice): Decision = when (notice) {
    is AcceptedNotice -> if (notice.mrn == current.mrn) Decision.Repeated else otherMrn(current.mrn, notice.mrn)

    is RefusedNotice -> REFUSED_AFTER_ACCEPTED

    is ReleasedNotice ->
        if (notice.mrn == current.mrn) Decision.Move(current.release(notice.at)) else otherMrn(current.mrn, notice.mrn)
}

private fun whenReleased(current: Released, notice: Notice): Decision = when (notice) {
    is AcceptedNotice -> if (notice.mrn == current.mrn) Decision.Repeated else otherMrn(current.mrn, notice.mrn)
    is RefusedNotice -> REFUSED_AFTER_ACCEPTED
    is ReleasedNotice -> if (notice.mrn == current.mrn) Decision.Repeated else otherMrn(current.mrn, notice.mrn)
}

private fun whenRefused(notice: Notice): Decision = when (notice) {
    is AcceptedNotice -> Decision.Conflict("the office accepted it, but it was refused before")
    is RefusedNotice -> Decision.Repeated
    is ReleasedNotice -> Decision.Conflict("the office released it, but it was refused before")
}

private val REFUSED_AFTER_ACCEPTED = Decision.Conflict("the office refused it, but it was accepted before")

private fun otherMrn(known: Mrn, named: Mrn) =
    Decision.Conflict("the office names the MRN ${named.text}, but it was accepted with ${known.text}")
