package dev.docket.office

import java.time.Duration

/** What goes wrong with one request that brings a declaration. */
sealed interface SendFault {
    /** B1: as if the office never got it. */
    data object LostRequest : SendFault

    /** B2: it is stored, but the client hears nothing. */
    data object LostAnswer : SendFault

    /** B3: it is stored [by] later, when the client has given up. */
    data class Slow(val by: Duration) : SendFault

    /** B4: the answer is 500, and nothing is stored. */
    data object Failure : SendFault

    /** B5: the answer is 500, although it is stored. */
    data object FailureAfterStoring : SendFault
}

/** What goes wrong with the notices of one declaration. */
enum class NoticeFault {
    /** B6: one comes again, with a new number and the same id. */
    TWICE,

    /** B7 */
    RELEASED_FIRST,

    /** B8 */
    LATE,
}

/** How a stored declaration goes on. */
data class Course(val isRefused: Boolean, val fault: NoticeFault?)

/** Decides what goes wrong. A test can name the faults itself. */
interface Faults {
    /** [attempt] is 1 when this LRN comes for the first time. */
    fun ofSending(lrn: String, attempt: Int): SendFault?

    /** [copy] is 1 when the office stores this LRN for the first time. */
    fun courseOf(lrn: String, copy: Int): Course
}
