package dev.docket.domain.filing

import dev.docket.domain.declaration.Lrn
import java.time.Duration
import java.time.Instant

/**
 * Half of the 48 hours in which the office refuses a second copy. So a slow first request that still arrives after the
 * last try meets that refusal. This is no setting, because with a longer time something could be filed twice.
 */
private val TOO_OLD = Duration.ofHours(24)

private const val LONGEST_WAIT_SECONDS = 60L

/** More than enough to pass the longest wait, and few enough that the shift cannot overflow. */
private const val MOST_DOUBLINGS = 6

/** What the office must still get. [firstSentAt] is null until the first try, and it never changes after that. */
public data class SendOrder(public val lrn: Lrn, public val firstSentAt: Instant?, public val attempts: Int) {
    init {
        require(attempts >= 0) { "a send order cannot have $attempts attempts" }
    }
}

public enum class OfficeSays { NOT_ASKED_YET, NEVER_HEARD_OF_IT }

public enum class NextStep { SEND, ASK_FIRST, GIVE_TO_PERSON }

/** An order that was sent before may have arrived, although no answer came back. So the office is asked first. */
public fun nextStep(order: SendOrder, officeSays: OfficeSays, now: Instant): NextStep {
    val firstSentAt = order.firstSentAt ?: return NextStep.SEND
    return when (officeSays) {
        OfficeSays.NOT_ASKED_YET -> NextStep.ASK_FIRST
        OfficeSays.NEVER_HEARD_OF_IT -> if (now < firstSentAt + TOO_OLD) NextStep.SEND else NextStep.GIVE_TO_PERSON
    }
}

/** 1, 2, 4, 8 and so on up to 60 seconds. [attempts] counts the one that has just failed too. */
public fun waitAfter(attempts: Int): Duration {
    require(attempts > 0) { "there is no wait before the first attempt" }
    val doublings = (attempts - 1).coerceAtMost(MOST_DOUBLINGS)
    return Duration.ofSeconds((1L shl doublings).coerceAtMost(LONGEST_WAIT_SECONDS))
}
