package dev.docket.office

import java.time.Duration

private val AGAIN = Duration.ofSeconds(30)
private val MUCH_LATER = Duration.ofHours(6)

/** What happens to a declaration, [after] the office stored it. */
internal enum class Event(val kind: NoticeKind, val after: Duration) {
    ACCEPTED(NoticeKind.ACCEPTED, Duration.ofSeconds(10)),
    REFUSED(NoticeKind.REFUSED, Duration.ofSeconds(10)),
    RELEASED(NoticeKind.RELEASED, Duration.ofMinutes(1)),
}

/** The notice about [event] goes out [wait] after the office stored the declaration. */
internal data class Sending(val event: Event, val wait: Duration)

internal fun Course.sendings(): List<Sending> {
    val onTime = (if (isRefused) listOf(Event.REFUSED) else listOf(Event.ACCEPTED, Event.RELEASED))
        .map { Sending(it, it.after) }
    val first = onTime.first()
    val last = onTime.last()
    return when (fault) {
        null -> onTime

        NoticeFault.TWICE -> onTime + first.copy(wait = last.wait + AGAIN)

        NoticeFault.RELEASED_FIRST ->
            if (isRefused) onTime else listOf(last, first.copy(wait = last.wait + AGAIN))

        NoticeFault.LATE -> onTime - last + last.copy(wait = last.wait + MUCH_LATER)
    }
}
