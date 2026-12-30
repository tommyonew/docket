package dev.docket.service.store

import dev.docket.domain.filing.NextStep
import dev.docket.service.office.officeMessage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** TX-4 and TX-5 of SPEC.md 4.2. */
class ClaimIT : SendOrderIT() {
    private fun elsewhereClaims(limit: Int = 4): List<String> =
        CompletableFuture.supplyAsync { orders.claim(limit) }.get(10, TimeUnit.SECONDS).map { it.order.lrn.text }

    @Test
    fun `a claim writes the lease and the time of the first sending, before anything is sent`() {
        val lrn = filed()
        passes(Duration.ofSeconds(1))
        val claimed = orders.claim(4).single()
        claimed.order.lrn shouldBe lrn
        claimed.step shouldBe NextStep.SEND
        Json.parseToJsonElement(claimed.body.json) shouldBe officeMessage(lrn.text)
        val now = NOW.plusSeconds(1)
        order(lrn) shouldBe OrderRow("WAITING", now, 0, NOW, leasedUntil = now.plus(LEASE), lastProblem = null)
    }

    @Test
    fun `an order that was claimed before is asked about first, and keeps the time of its first sending`() {
        val lrn = filed()
        orders.claim(4)
        passes(LEASE)
        val again = orders.claim(4).single()
        again.step shouldBe NextStep.ASK_FIRST
        again.order.firstSentAt shouldBe NOW
        order(lrn).firstSentAt shouldBe NOW
        order(lrn).leasedUntil shouldBe NOW.plus(LEASE).plus(LEASE)
    }

    @Test
    fun `nobody else gets an order before its lease is over`() {
        val lrn = filed()
        orders.claim(4).size shouldBe 1
        passes(LEASE.minusMillis(1))
        orders.claim(4) shouldBe emptyList()
        passes(Duration.ofMillis(1))
        orders.claim(4).map { it.order.lrn } shouldBe listOf(lrn)
    }

    @Test
    fun `an order that another claim is just taking is left out, and nobody waits for it`() {
        val first = filed("r-1")
        val second = filed("r-2")
        transactions.executeWithoutResult {
            jdbc.sql("SELECT lrn FROM send_order WHERE lrn = :lrn FOR UPDATE").param("lrn", first.text)
                .query(String::class.java).single()
            elsewhereClaims() shouldBe listOf(second.text)
        }
        elsewhereClaims() shouldBe listOf(first.text)
    }

    @Test
    fun `claims at the same time never give an order to two workers`() {
        val filed = (1..12).map { filed("r-$it").text }
        val workers = (1..6).map { CompletableFuture.supplyAsync { orders.claim(2) } }
        val taken = workers.flatMap { it.get(10, TimeUnit.SECONDS) }.map { it.order.lrn.text }
        taken shouldContainExactlyInAnyOrder filed.filter { it in taken }
        (taken + orders.claim(12).map { it.order.lrn.text }) shouldContainExactlyInAnyOrder filed
    }

    @Test
    fun `the ones that wait longest come first, and no more than the limit`() {
        val late = filed("r-1")
        clock.time = NOW.minusSeconds(60)
        val early = (2..4).map { filed("r-$it") }
        clock.time = NOW
        orders.claim(2).map { it.order.lrn } shouldBe early.take(2)
        orders.claim(4).map { it.order.lrn } shouldBe listOf(early.last(), late)
    }

    @Test
    fun `an order is due from its time on, and not before`() {
        val lrn = filed()
        orders.finish(orders.claim(4).single(), TryResult.TryLater("planted"))
        order(lrn).nextTryAt shouldBe NOW.plusSeconds(1)
        passes(Duration.ofMillis(999))
        orders.claim(4) shouldBe emptyList()
        passes(Duration.ofMillis(1))
        orders.claim(4).size shouldBe 1
    }

    @Test
    fun `each try that ends without an answer waits longer, up to a minute`() {
        val lrn = filed()
        val waits = (1..8).map { count ->
            orders.finish(orders.claim(4).single(), TryResult.TryLater("problem $count"))
            val row = order(lrn)
            row shouldBe OrderRow("WAITING", NOW, count, row.nextTryAt, leasedUntil = null, "problem $count")
            val wait = Duration.between(clock.time, row.nextTryAt)
            passes(wait)
            wait.toSeconds()
        }
        waits shouldBe listOf(1L, 2, 4, 8, 16, 32, 60, 60)
    }

    @Test
    fun `an order that the office has, or that a person gets, is never claimed again`() {
        val received = filed("r-1")
        val given = filed("r-2")
        val (first, second) = orders.claim(4)
        orders.finish(first, TryResult.Received)
        orders.finish(second, TryResult.ForPerson("a person must look"))
        order(received) shouldBe OrderRow("RECEIVED", NOW, 1, NOW, leasedUntil = null, lastProblem = null)
        order(given) shouldBe OrderRow("WITH_PERSON", NOW, 1, NOW, leasedUntil = null, "a person must look")
        passes(Duration.ofDays(3))
        orders.claim(4) shouldBe emptyList()
    }

    @Test
    fun `a problem that is over is not kept`() {
        val lrn = filed()
        orders.finish(orders.claim(4).single(), TryResult.TryLater("planted"))
        passes(Duration.ofSeconds(1))
        orders.finish(orders.claim(4).single(), TryResult.Received)
        order(lrn).lastProblem shouldBe null
        order(lrn).attempts shouldBe 2
    }

    @Test
    fun `a worker that comes back after its lease changes nothing for the next one`() {
        val lrn = filed()
        val slow = orders.claim(4).single()
        passes(LEASE)
        val next = orders.claim(4).single()
        val before = order(lrn)
        listOf(TryResult.TryLater("late"), TryResult.ForPerson("late"), TryResult.Received).forEach {
            orders.finish(slow, it)
            order(lrn) shouldBe before
        }
        orders.finish(next, TryResult.Received)
        order(lrn).status shouldBe "RECEIVED"
    }

    @Test
    fun `a result does not wake up an order that is done already`() {
        val lrn = filed()
        val claimed = orders.claim(4).single()
        // A notice can say so while the worker still waits for its answer (TX-7).
        jdbc.sql("UPDATE send_order SET status = 'RECEIVED'").update()
        orders.finish(claimed, TryResult.TryLater("planted"))
        order(lrn).status shouldBe "RECEIVED"
        order(lrn).lastProblem shouldBe null
    }

    @Test
    fun `a claim that fails at its commit leaves nothing behind`() {
        val lrn = filed()
        plantError("CONSTRAINT TRIGGER planted AFTER UPDATE ON send_order DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { orders.claim(4) }
        order(lrn) shouldBe OrderRow("WAITING", null, 0, NOW, leasedUntil = null, lastProblem = null)
    }

    @Test
    fun `an order with an LRN that does not come from its declaration is never given out`() {
        filed()
        val wrong = "DK000000000999"
        val body = jdbc.sql("DELETE FROM send_order RETURNING body::text").query(String::class.java).single()
        jdbc.sql("UPDATE declaration SET lrn = '$wrong'").update()
        jdbc.sql(
            """
            INSERT INTO send_order (lrn, body, status, attempts, next_try_at)
            VALUES ('$wrong', CAST(:body AS JSONB), 'WAITING', 0, '$NOW')
            """,
        ).param("body", body).update()
        shouldThrow<IllegalStateException> { orders.claim(4) }
    }

    @Test
    fun `a time is cut to microseconds, so the lease is found again`() {
        val lrn = filed()
        clock.time = Instant.parse("2026-12-27T10:00:01.123456789Z")
        orders.finish(orders.claim(4).single(), TryResult.Received)
        order(lrn).status shouldBe "RECEIVED"
    }
}
