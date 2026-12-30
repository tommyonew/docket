package dev.docket.office

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.PriorityQueue

private val SAME_LRN_REFUSED = Duration.ofHours(48)
private const val NOTICES_AT_ONCE = 100

/** The books, the notices and everything that is still to come. One thread at a time may use it. */
internal class Office(private val clock: Clock, private val faults: Faults, private val watcher: Watcher) {
    private class Stored(val at: Instant, val filing: Filing)

    private class Due(val at: Instant, val number: Int, val action: () -> Unit)

    private val stored = mutableListOf<Stored>()
    private val sent = mutableListOf<Notice>()
    private val attempts = mutableMapOf<String, Int>()

    /** Two things that are due at the same time happen in the order in which they were planned. */
    private val agenda = PriorityQueue(compareBy(Due::at, Due::number))

    // These three only count up or follow the clock: how much was planned, how many notices exist, what time it is.
    private var planned = 0
    private var noticeIds = 0
    private var time = clock.instant()

    val books: List<Entry> get() = stored.map { it.toEntry() }

    /** Does what was due since the last request. Each thing happens at its own time and not at the time of the clock. */
    fun catchUp() {
        val now = clock.instant()
        while (true) {
            val due = agenda.peek()?.takeIf { it.at <= now } ?: break
            agenda.remove()
            time = due.at
            due.action()
        }
        time = now
    }

    /** What goes wrong with this request. Each call counts as one more attempt. */
    fun faultOfNextAttempt(lrn: String): SendFault? {
        val attempt = (attempts[lrn] ?: 0) + 1
        attempts[lrn] = attempt
        return faults.ofSending(lrn, attempt)?.also { watcher.sees(lrn, it.incident()) }
    }

    /** False when the office stored this LRN less than 48 hours ago. Then it stores nothing. */
    fun store(filing: Filing): Boolean {
        val last = lastOf(filing.lrn)
        if (last != null && time < last.at + SAME_LRN_REFUSED) {
            watcher.sees(filing.lrn, Incident.COPY_REFUSED)
            return false
        }
        stored += Stored(time, filing)
        planNotices(filing.lrn, mrn(stored.size))
        return true
    }

    fun later(wait: Duration, action: () -> Unit) {
        agenda += Due(time + wait, planned++, action)
    }

    fun find(lrn: String): Entry? = lastOf(lrn)?.toEntry()

    fun notices(after: Long): List<Notice> = sent.filter { it.seq > after }.take(NOTICES_AT_ONCE)

    private fun lastOf(lrn: String): Stored? = stored.lastOrNull { it.filing.lrn == lrn }

    private fun planNotices(lrn: String, mrn: String) {
        val course = faults.courseOf(lrn, copy = stored.count { it.filing.lrn == lrn })
        course.incident()?.let { watcher.sees(lrn, it) }
        // The same event has one notice, also when it is sent twice.
        val notices = mutableMapOf<Event, Notice>()
        course.sendings().forEach { sending ->
            val notice = notices.getOrPut(sending.event) { noticeOf(sending.event, lrn, mrn) }
            later(sending.wait) { sent += notice.copy(seq = sent.size + 1L) }
        }
    }

    /** It gets its number when it goes out. */
    private fun noticeOf(event: Event, lrn: String, mrn: String): Notice {
        val isRefused = event == Event.REFUSED
        return Notice(
            seq = 0,
            noticeId = "n-${++noticeIds}",
            lrn = lrn,
            kind = event.kind,
            mrn = mrn.takeUnless { isRefused },
            at = (time + event.after).toString(),
            problems = if (isRefused) listOf("The importer is not known.") else emptyList(),
        )
    }

    /** Like a real one: the year, the country and 14 more characters. */
    private fun mrn(number: Int): String {
        val year = time.atOffset(ZoneOffset.UTC).year % 100
        return "${year}GB${"$number".padStart(14, '0')}"
    }

    private fun Stored.toEntry() = Entry(at.toString(), filing)
}
