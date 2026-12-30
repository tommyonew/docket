package dev.docket.office

import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

private val LRNS = (1..2000).map { "DK" + "$it".padStart(12, '0') }

private val FAULTS = listOf("LostRequest", "LostAnswer", "Slow", "Failure", "FailureAfterStoring")

private fun nameOf(fault: SendFault?) = if (fault is SendFault.Slow) "Slow" else "$fault"

class FaultPlanTest {
    /** Each fault hits one in twenty, so 20,000 pairs that know nothing of each other have about 50 of each kind. */
    private fun shouldKnowNothingOfEachOther(pairs: List<Pair<SendFault?, SendFault?>>) {
        pairs.size shouldBeInRange 19_000..20_000
        val counts = pairs.groupingBy { (one, other) -> nameOf(one) to nameOf(other) }.eachCount()
        val every = FAULTS.flatMap { one -> FAULTS.map { other -> one to other } }
        every.filter { counts.getOrDefault(it, 0) !in 20..90 } shouldBe emptyList()
    }

    private fun sending(seed: Long, lrns: List<String> = LRNS) =
        FaultPlan(seed).let { plan -> lrns.associateWith { lrn -> (1..3).map { plan.ofSending(lrn, it) } } }

    private fun courses(seed: Long, lrns: List<String> = LRNS) =
        FaultPlan(seed).let { plan -> lrns.associateWith { lrn -> (1..2).map { plan.courseOf(lrn, it) } } }

    @Test
    fun `the same seed gives the same faults, also in another order`() {
        sending(7, LRNS.reversed()) shouldBe sending(7)
        courses(7, LRNS.reversed()) shouldBe courses(7)
    }

    @Test
    fun `another seed, another declaration and another attempt have other faults`() {
        sending(8) shouldNotBe sending(7)
        courses(8) shouldNotBe courses(7)
        sending(7).values.toSet().size shouldNotBe 1
        sending(7).values.map { it[0] } shouldNotBe sending(7).values.map { it[1] }
        courses(7).values.map { it[0] } shouldNotBe courses(7).values.map { it[1] }
    }

    @Test
    fun `each fault of sending hits about one request in twenty`() {
        val first = sending(7).values.map { it.first() }
        val kinds = listOf(
            first.count { it == SendFault.LostRequest },
            first.count { it == SendFault.LostAnswer },
            first.count { it is SendFault.Slow },
            first.count { it == SendFault.Failure },
            first.count { it == SendFault.FailureAfterStoring },
        )
        kinds.forEach { it shouldBeInRange 60..140 }
        first.count { it == null } shouldBe 2000 - kinds.sum()
    }

    @Test
    fun `a slow request comes 6 to 60 seconds later`() {
        val waits = (1L..5).flatMap { seed -> sending(seed).values.flatten() }.filterIsInstance<SendFault.Slow>()
            .map { it.by.toSeconds() }
        waits.forEach { it shouldBeInRange 6L..60 }
        waits.toSet().size shouldBe 55
    }

    @Test
    fun `each fault of sending can come after each other one, as often as chance says`() {
        val attempts = (1L..10).flatMap { seed -> sending(seed).values }
        shouldKnowNothingOfEachOther(attempts.map { it[0] to it[1] })
        shouldKnowNothingOfEachOther(attempts.map { it[1] to it[2] })
    }

    @Test
    fun `the faults of one declaration say nothing about the next one`() {
        shouldKnowNothingOfEachOther((1L..10).flatMap { seed -> sending(seed).values.map { it[0] }.zipWithNext() })
    }

    @Test
    fun `what goes wrong with sending says nothing about the course`() {
        val plan = FaultPlan(7)
        val lost = LRNS.filter { plan.ofSending(it, attempt = 1) == SendFault.LostRequest }
        lost.map { plan.courseOf(it, copy = 1).isRefused }.toSet() shouldBe setOf(true, false)
        lost.map { plan.courseOf(it, copy = 1).fault }.toSet().size shouldBe 4
    }

    @Test
    fun `about one declaration in twenty is refused, and each fault of a notice hits about one in ten`() {
        val courses = courses(7).values.map { it.first() }
        courses.count { it.isRefused } shouldBeInRange 60..140
        NoticeFault.entries.forEach { fault -> courses.count { it.fault == fault } shouldBeInRange 140..260 }
        courses.filter { it.isRefused }.forEach { it.fault shouldBeIn NoticeFault.entries + null }
        courses.filter { it.isRefused }.map { it.fault }.toSet().size shouldBe 4
    }
}
