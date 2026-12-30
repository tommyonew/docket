package dev.docket.office

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Duration
import kotlin.random.Random

private const val SLOWEST_SECONDS = 60L

/** Longer than the 5 seconds after which the client gives up. */
private const val FASTEST_SLOW_SECONDS = 6L

/** The faults of one run. The same seed gives the same ones, also when the requests come in another order. */
class FaultPlan(private val seed: Long) : Faults {
    override fun ofSending(lrn: String, attempt: Int): SendFault? {
        val random = randomFor("sending", lrn, attempt)
        return when (random.nextInt(20)) {
            0 -> SendFault.LostRequest
            1 -> SendFault.LostAnswer
            2 -> SendFault.Slow(Duration.ofSeconds(random.nextLong(FASTEST_SLOW_SECONDS, SLOWEST_SECONDS + 1)))
            3 -> SendFault.Failure
            4 -> SendFault.FailureAfterStoring
            else -> null
        }
    }

    override fun courseOf(lrn: String, copy: Int): Course {
        val random = randomFor("course", lrn, copy)
        return Course(isRefused = random.nextInt(20) == 0, fault = NoticeFault.entries.getOrNull(random.nextInt(10)))
    }

    /**
     * Every question has random numbers of its own. With one row for all, the order of the requests would matter.
     * With `hashCode`, two attempts would have almost the same number, and some faults would never follow each other.
     */
    private fun randomFor(question: String, lrn: String, count: Int): Random {
        val text = "$seed $question $lrn $count"
        val digest = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
        return Random(ByteBuffer.wrap(digest).getLong())
    }
}
