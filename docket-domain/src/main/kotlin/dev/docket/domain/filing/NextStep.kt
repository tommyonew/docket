package dev.docket.domain.filing

import dev.docket.domain.declaration.Lrn
import java.time.Duration
import java.time.Instant

/** What the office must still get. [firstSentAt] is null until the first try, and it never changes after that. */
public data class SendOrder(public val lrn: Lrn, public val firstSentAt: Instant?, public val attempts: Int)

public enum class OfficeSays { NOT_ASKED_YET, NEVER_HEARD_OF_IT }

public enum class NextStep { SEND, ASK_FIRST, GIVE_TO_PERSON }

public fun nextStep(order: SendOrder, officeSays: OfficeSays, now: Instant): NextStep = TODO("$order $officeSays $now")

public fun waitAfter(attempts: Int): Duration = TODO("$attempts")
