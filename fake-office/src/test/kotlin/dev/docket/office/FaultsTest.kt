package dev.docket.office

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldNotBeInstanceOf
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

private const val KNOWN = "/declarations/DK000000000123"

/** Each fault of SPEC.md 5.2, as the client sees it. */
class FaultsTest : OfficeTest() {
    /** Real time. A client that gives up before the office has read the request would test nothing. */
    private fun sendAndGiveUp() {
        shouldThrow<HttpTimeoutException> { client.send(patience = Duration.ofSeconds(1)) }
        withClue("requests that the office has not read") { faults.asked.count shouldBe 0 }
    }

    @Test
    fun `B1 - the request is lost, so there is no answer and nothing is stored`() {
        faults.sending[1] = SendFault.LostRequest
        shouldThrow<IOException> { client.send() }
        client.get(KNOWN).status shouldBe 404
        client.send() shouldBe 202
        client.books().size shouldBe 1
    }

    @Test
    fun `B2 - the answer is lost, but the declaration is stored`() {
        faults.sending[1] = SendFault.LostAnswer
        shouldThrow<IOException> { client.send() }
        client.get(KNOWN).status shouldBe 200
        client.send() shouldBe 409
        client.books().size shouldBe 1
    }

    @Test
    fun `B3 - a slow request is stored after the client has given up and asked`() {
        faults.sending[1] = SendFault.Slow(Duration.ofSeconds(40))
        sendAndGiveUp()
        clock.time = START + Duration.ofSeconds(39)
        client.get(KNOWN).status shouldBe 404
        clock.time = START + Duration.ofSeconds(45)
        client.get(KNOWN).status shouldBe 200
        client.books().single().receivedAt shouldBe "2026-12-28T03:00:40Z"
        clock.time = START + Duration.ofSeconds(50)
        client.notices().single().at shouldBe "2026-12-28T03:00:50Z"
    }

    @Test
    fun `B3 - a client that still waits then sees a broken connection and no answer`() {
        faults.sending[1] = SendFault.Slow(Duration.ofSeconds(40))
        val waiting = CompletableFuture.supplyAsync { client.send() }
        faults.asked.await()
        clock.time = START + Duration.ofSeconds(39)
        client.get(KNOWN).status shouldBe 404
        waiting.isDone shouldBe false
        clock.time = START + Duration.ofSeconds(40)
        client.get(KNOWN).status shouldBe 200
        val seen = shouldThrow<ExecutionException> { waiting.get() }.cause
        seen.shouldBeInstanceOf<IOException>()
        // The client would also stop after 5 seconds by itself.
        seen.shouldNotBeInstanceOf<HttpTimeoutException>()
    }

    @Test
    fun `B3 - a slow request that comes after its copy is not stored again`() {
        faults.sending[1] = SendFault.Slow(Duration.ofSeconds(40))
        sendAndGiveUp()
        clock.time = START + Duration.ofSeconds(10)
        client.send() shouldBe 202
        clock.time = START + Duration.ofSeconds(60)
        client.books().single().receivedAt shouldBe "2026-12-28T03:00:10Z"
    }

    @Test
    fun `B4 - the office answers 500 and has stored nothing`() {
        faults.sending[1] = SendFault.Failure
        client.send() shouldBe 500
        client.get(KNOWN).status shouldBe 404
        client.send() shouldBe 202
    }

    @Test
    fun `B5 - the office answers 500 although it has stored the declaration`() {
        faults.sending[1] = SendFault.FailureAfterStoring
        client.send() shouldBe 500
        client.get(KNOWN).status shouldBe 200
        client.send() shouldBe 409
        client.books().size shouldBe 1
    }

    @Test
    fun `B1 to B5 - every request can meet a fault, also when the office has the declaration already`() {
        faults.sending[1] = SendFault.Failure
        faults.sending[2] = SendFault.LostAnswer
        faults.sending[3] = SendFault.Failure
        faults.sending[4] = SendFault.LostRequest
        faults.sending[5] = SendFault.FailureAfterStoring
        client.send() shouldBe 500
        client.books() shouldBe emptyList()
        shouldThrow<IOException> { client.send() }
        val stored = client.books().single()
        client.send() shouldBe 500
        shouldThrow<IOException> { client.send() }
        client.send() shouldBe 500
        client.send() shouldBe 409
        client.books() shouldBe listOf(stored)
    }

    @Test
    fun `B6 - a notice comes twice, with a new number and the same id`() {
        faults.course = Course(isRefused = false, fault = NoticeFault.TWICE)
        client.send()
        clock.time = START + Duration.ofSeconds(89)
        client.notices().map { it.kind } shouldBe listOf(NoticeKind.ACCEPTED, NoticeKind.RELEASED)
        clock.time = START + Duration.ofSeconds(90)
        val (accepted, _, again) = client.notices()
        again shouldBe accepted.copy(seq = 3)
        clock.time = START + Duration.ofDays(3)
        client.notices().size shouldBe 3
    }

    @Test
    fun `B6 - a refusal comes twice too`() {
        faults.course = Course(isRefused = true, fault = NoticeFault.TWICE)
        client.send()
        clock.time = START + Duration.ofSeconds(40)
        val (refused, again) = client.notices()
        again shouldBe refused.copy(seq = 2)
    }

    @Test
    fun `B7 - released comes before accepted`() {
        faults.course = Course(isRefused = false, fault = NoticeFault.RELEASED_FIRST)
        client.send()
        clock.time = START + Duration.ofSeconds(89)
        client.notices().map { it.kind } shouldBe listOf(NoticeKind.RELEASED)
        clock.time = START + Duration.ofSeconds(90)
        client.notices().map { "${it.seq} ${it.kind} ${it.at}" } shouldBe
            listOf("1 RELEASED 2026-12-28T03:01:00Z", "2 ACCEPTED 2026-12-28T03:00:10Z")
    }

    @Test
    fun `B7 - a refused declaration has only one notice, so nothing changes`() {
        faults.course = Course(isRefused = true, fault = NoticeFault.RELEASED_FIRST)
        client.send()
        clock.time = START + Duration.ofSeconds(10)
        val refused = client.notices().single()
        "${refused.kind} ${refused.at}" shouldBe "REFUSED 2026-12-28T03:00:10Z"
        clock.time = START + Duration.ofDays(3)
        client.notices() shouldBe listOf(refused)
    }

    @Test
    fun `B8 - a notice comes hours later, after newer ones and with the time when it happened`() {
        faults.course = Course(isRefused = false, fault = NoticeFault.LATE)
        client.send()
        faults.course = Course(isRefused = false, fault = null)
        clock.time = START + Duration.ofHours(1)
        client.send(declaration("DK000000000124"))
        clock.time = START + Duration.ofHours(6).plusSeconds(59)
        client.notices().map { "${it.lrn.takeLast(1)} ${it.kind}" } shouldBe
            listOf("3 ACCEPTED", "4 ACCEPTED", "4 RELEASED")
        clock.time = START + Duration.ofHours(6).plusSeconds(60)
        val late = client.notices(after = 3).single()
        "${late.lrn.takeLast(1)} ${late.kind} ${late.at}" shouldBe "3 RELEASED 2026-12-28T03:01:00Z"
    }

    @Test
    fun `B8 - a refusal comes hours later too`() {
        faults.course = Course(isRefused = true, fault = NoticeFault.LATE)
        client.send()
        clock.time = START + Duration.ofHours(6).plusSeconds(9)
        client.notices() shouldBe emptyList()
        clock.time = START + Duration.ofHours(6).plusSeconds(10)
        client.notices().map { "${it.kind} ${it.at}" } shouldBe listOf("REFUSED 2026-12-28T03:00:10Z")
    }
}
