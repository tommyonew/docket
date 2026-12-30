package dev.docket.domain.filing

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.Sent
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
public fun decide(current: Declaration, notice: Notice): Decision = TODO("$current $notice")
