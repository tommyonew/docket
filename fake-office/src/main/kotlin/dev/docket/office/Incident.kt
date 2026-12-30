package dev.docket.office

/** What happens inside the office and what no client can see. [text] goes on after the LRN. */
enum class Incident(val text: String) {
    REQUEST_LOST("B1, the request is lost"),
    ANSWER_LOST("B2, the answer is lost"),
    SLOW("B3, the request is slow and comes later"),
    FAILURE("B4, the answer is 500 and nothing is stored"),
    FAILURE_AFTER_STORING("B5, the answer is 500 although the declaration is stored"),
    NOTICE_TWICE("B6, a notice will come twice"),
    RELEASED_FIRST("B7, released will come before accepted"),
    NOTICE_LATE("B8, a notice will come hours later"),
    COPY_REFUSED("a second copy is refused"),
}

/** Whoever started the office. It is called by the thread of the office, so it must be fast. */
fun interface Watcher {
    fun sees(lrn: String, incident: Incident)
}

internal fun SendFault.incident(): Incident = when (this) {
    SendFault.LostRequest -> Incident.REQUEST_LOST
    SendFault.LostAnswer -> Incident.ANSWER_LOST
    is SendFault.Slow -> Incident.SLOW
    SendFault.Failure -> Incident.FAILURE
    SendFault.FailureAfterStoring -> Incident.FAILURE_AFTER_STORING
}

/** Null when nothing goes wrong. A refused declaration has one notice, so its order cannot be wrong. */
internal fun Course.incident(): Incident? = when (fault) {
    null -> null
    NoticeFault.TWICE -> Incident.NOTICE_TWICE
    NoticeFault.RELEASED_FIRST -> Incident.RELEASED_FIRST.takeUnless { isRefused }
    NoticeFault.LATE -> Incident.NOTICE_LATE
}
