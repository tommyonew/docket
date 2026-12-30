package dev.docket.service.work

import dev.docket.domain.declaration.Lrn
import dev.docket.office.SendFault
import dev.docket.service.office.FixedOffice
import dev.docket.service.office.body
import dev.docket.service.office.officeMessage
import dev.docket.service.store.LEASE
import dev.docket.service.store.NOW
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** One order: each fault of the office, a crash at each point, and the 24 hours. */
class FilingWorkerIT : WorkerIT() {
    private fun meets(vararg faults: SendFault) {
        office.faults.ofSending = { _, attempt -> faults.getOrNull(attempt - 1) }
    }

    /** The office has this one and no other, exactly once. */
    private fun hasOnce(lrn: Lrn) {
        order(lrn).status shouldBe "RECEIVED"
        office.books() shouldBe listOf(officeMessage(lrn.text))
    }

    /** Files a declaration, whose first sending meets [fault], and gives back how often it was sent in all. */
    private fun sendingsWith(fault: SendFault, timeout: Duration = PATIENT): Int {
        meets(fault)
        val lrn = filed()
        work(timeout)
        order(lrn).status shouldBe "WAITING"
        repeat(4) {
            passes(Duration.ofSeconds(20))
            work(timeout)
        }
        hasOnce(lrn)
        return office.faults.sent.size
    }

    @Test
    fun `without a fault one sending is enough`() {
        val lrn = filed()
        work()
        hasOnce(lrn)
        passes(Duration.ofDays(3))
        work()
        office.faults.sent shouldBe listOf(lrn.text)
    }

    @Test
    fun `B1 - after a lost request the office gets it with the second sending`() {
        sendingsWith(SendFault.LostRequest) shouldBe 2
    }

    @Test
    fun `B2 - after a lost answer the question finds it, and it is not sent again`() {
        sendingsWith(SendFault.LostAnswer) shouldBe 1
    }

    @Test
    fun `B3 - a slow request that arrives after the second one changes nothing`() {
        sendingsWith(SendFault.Slow(Duration.ofSeconds(40)), IMPATIENT) shouldBe 2
    }

    @Test
    fun `B3 - a slow request that arrives before the question is found`() {
        sendingsWith(SendFault.Slow(Duration.ofSeconds(10)), IMPATIENT) shouldBe 1
    }

    @Test
    fun `B4 - after a 500 the office gets it with the second sending`() {
        sendingsWith(SendFault.Failure) shouldBe 2
    }

    @Test
    fun `B5 - after a 500 that was stored all the same, it is not sent again`() {
        sendingsWith(SendFault.FailureAfterStoring) shouldBe 1
    }

    @Test
    fun `the time of the first sending is stored before the office gets anything`() {
        val lrn = filed()
        val seen = CopyOnWriteArrayList<Instant?>()
        office.faults.ofSending = { _, _ ->
            seen += order(lrn).firstSentAt
            null
        }
        passes(Duration.ofSeconds(1))
        work()
        seen shouldBe listOf(NOW.plusSeconds(1))
    }

    @Test
    fun `a crash between the claim and the sending leads to a question, and then it is sent`() {
        val lrn = filed()
        orders.claim(4)
        work()
        office.faults.sent shouldBe emptyList()
        passes(LEASE)
        work()
        hasOnce(lrn)
    }

    @Test
    fun `a crash between the sending and its result leads to a question, and it is not sent again`() {
        val lrn = filed()
        val claimed = orders.claim(4).single()
        runBlocking { client().send(claimed.body) }
        passes(LEASE)
        work()
        hasOnce(lrn)
        office.faults.sent.size shouldBe 1
    }

    @Test
    fun `a 409 for the first sending counts as received`() {
        val lrn = filed()
        runBlocking { client().send(body(lrn.declaration.value)) }
        work()
        hasOnce(lrn)
        order(lrn).lastProblem shouldBe null
    }

    @Test
    fun `just under 24 hours after the first sending it is sent again`() {
        meets(SendFault.LostRequest)
        val lrn = filed()
        work()
        passes(Duration.ofHours(24).minusSeconds(1))
        work()
        hasOnce(lrn)
    }

    @Test
    fun `24 hours after the first sending a person gets it, and it is not sent again`() {
        meets(SendFault.LostRequest)
        val lrn = filed()
        work()
        passes(Duration.ofHours(24))
        work()
        order(lrn).status shouldBe "WITH_PERSON"
        order(lrn).lastProblem shouldBe "the office has never heard of it, 24 hours or more after the first try"
        passes(Duration.ofDays(3))
        work()
        office.faults.sent.size shouldBe 1
        office.books() shouldBe emptyList()
    }

    @Test
    fun `after three days the question still finds what the office has`() {
        meets(SendFault.LostAnswer)
        val lrn = filed()
        work()
        passes(Duration.ofDays(3))
        work()
        hasOnce(lrn)
        office.faults.sent.size shouldBe 1
    }

    @Test
    fun `without an answer to the question nothing is sent, also when a day is over`() {
        meets(SendFault.LostRequest)
        val lrn = filed()
        work()
        office.close()
        passes(Duration.ofHours(24))
        work()
        val row = order(lrn)
        listOf(row.status, row.attempts, row.lastProblem) shouldBe listOf("WAITING", 2, "the office cannot be reached")
        row.nextTryAt shouldBe clock.time.plusSeconds(2)
    }

    @Test
    fun `an unclear answer to the question is no reason to send, not even when a day is over`() {
        val lrn = filed()
        orders.claim(4)
        FixedOffice(toQuestion = 503, toSending = 202).use { unclear ->
            listOf(LEASE, Duration.ofHours(24)).forEach {
                passes(it)
                runBlocking { worker(client(url = unclear.url)).sendDue() }
            }
            unclear.requests shouldBe listOf("GET", "GET")
        }
        order(lrn).status shouldBe "WAITING"
        order(lrn).lastProblem shouldBe "the office answered 503"
    }

    @Test
    fun `after a crash the question comes before the sending`() {
        filed()
        orders.claim(4)
        passes(LEASE)
        FixedOffice(toQuestion = 404, toSending = 202).use { office ->
            runBlocking { worker(client(url = office.url)).sendDue() }
            office.requests shouldBe listOf("GET", "POST")
        }
    }

    @Test
    fun `a body that the office cannot read goes to a person`() {
        val lrn = filed()
        jdbc.sql("UPDATE send_order SET body = '{}'").update()
        work()
        order(lrn).status shouldBe "WITH_PERSON"
        order(lrn).lastProblem shouldBe "the office cannot read the declaration"
    }

    @Test
    fun `a service that stops in the middle of a request loses no order`() {
        meets(SendFault.Slow(Duration.ofSeconds(40)))
        val lrn = filed()
        val timer = WorkTimer("filing", Duration.ofMillis(1)) { worker().sendDue() }
        timer.start()
        office.faults.reached.await(10, TimeUnit.SECONDS) shouldBe true
        val stopped = CountDownLatch(1)
        timer.stop { stopped.countDown() }
        // It does not wait for the five seconds after which the client would give up by itself.
        stopped.await(3, TimeUnit.SECONDS) shouldBe true
        order(lrn).status shouldBe "WAITING"
        order(lrn).attempts shouldBe 0
        passes(LEASE)
        work()
        passes(Duration.ofMinutes(1))
        hasOnce(lrn)
    }
}
