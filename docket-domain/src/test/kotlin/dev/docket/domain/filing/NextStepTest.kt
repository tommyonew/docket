package dev.docket.domain.filing

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Lrn
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

private val FIRST: Instant = Instant.parse("2026-12-27T10:00:00Z")
private val LRN = Lrn(DeclarationId(123))

/** The table of SPEC.md 5.3. */
class NextStepTest {
    private val sentBefore = SendOrder(LRN, firstSentAt = FIRST, attempts = 1)

    private fun after(wait: Duration, officeSays: OfficeSays) = nextStep(sentBefore, officeSays, FIRST.plus(wait))

    @Test
    fun `an order that was never sent is sent, whatever the office says`() {
        val neverSent = SendOrder(LRN, firstSentAt = null, attempts = 0)
        OfficeSays.entries.map { nextStep(neverSent, it, FIRST) } shouldBe listOf(NextStep.SEND, NextStep.SEND)
    }

    @Test
    fun `an order that was sent before needs a question first, however old it is`() {
        val waits = listOf(Duration.ZERO, Duration.ofSeconds(1), Duration.ofHours(24), Duration.ofDays(3))
        waits.map { after(it, OfficeSays.NOT_ASKED_YET) } shouldBe waits.map { NextStep.ASK_FIRST }
    }

    @Test
    fun `less than 24 hours after the first try it is sent again when the office never heard of it`() {
        val waits = listOf(Duration.ofSeconds(1), Duration.ofHours(23), Duration.ofHours(24).minusNanos(1000))
        waits.map { after(it, OfficeSays.NEVER_HEARD_OF_IT) } shouldBe waits.map { NextStep.SEND }
    }

    @Test
    fun `exactly 24 hours after the first try is too old, so a person decides`() {
        val waits = listOf(Duration.ofHours(24), Duration.ofHours(25), Duration.ofDays(3))
        waits.map { after(it, OfficeSays.NEVER_HEARD_OF_IT) } shouldBe waits.map { NextStep.GIVE_TO_PERSON }
    }

    @Test
    fun `the wait doubles and stops at 60 seconds`() {
        (1..9).map { waitAfter(it).toSeconds() } shouldBe listOf(1L, 2, 4, 8, 16, 32, 60, 60, 60)
        waitAfter(Int.MAX_VALUE) shouldBe Duration.ofSeconds(60)
    }

    @Test
    fun `there is no wait before the first attempt, and no count below 0`() {
        shouldThrow<IllegalArgumentException> { waitAfter(0) }
        shouldThrow<IllegalArgumentException> { SendOrder(LRN, firstSentAt = null, attempts = -1) }
    }
}
