package dev.docket.domain.filing

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.ID
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.MRN
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.PROBLEMS
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.accepted
import dev.docket.domain.declaration.draft
import dev.docket.domain.declaration.filing
import dev.docket.domain.declaration.needsBroker
import dev.docket.domain.declaration.ready
import dev.docket.domain.declaration.refused
import dev.docket.domain.declaration.released
import dev.docket.domain.filing.Notice.AcceptedNotice
import dev.docket.domain.filing.Notice.RefusedNotice
import dev.docket.domain.filing.Notice.ReleasedNotice
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Instant

private val LRN = Lrn(ID)
private val AT: Instant = Instant.parse("2026-12-30T08:15:00Z")
private val OTHER_MRN = Mrn("26GB00000000000010")

/** Every cell of the table in SPEC.md 3.6. */
class DecideTest {
    private val isAccepted = AcceptedNotice(LRN, AT, MRN)
    private val isAcceptedOtherwise = AcceptedNotice(LRN, AT, OTHER_MRN)
    private val isRefused = RefusedNotice(LRN, AT, PROBLEMS)
    private val isReleased = ReleasedNotice(LRN, AT, MRN)
    private val isReleasedOtherwise = ReleasedNotice(LRN, AT, OTHER_MRN)

    private fun moved(current: Declaration, notice: Notice): Declaration =
        decide(current, notice).shouldBeInstanceOf<Decision.Move>().next

    private fun conflict(current: Declaration, notice: Notice): String = withClue("$notice") {
        decide(current, notice).shouldBeInstanceOf<Decision.Conflict>().why
    }

    @Test
    fun `filing and accepted - it moves, with the MRN and the time of the office`() {
        val next = moved(filing, isAccepted).shouldBeInstanceOf<Accepted>()
        next.mrn shouldBe MRN
        next.acceptedAt shouldBe AT
        next.assessment shouldBe filing.assessment
    }

    @Test
    fun `filing and refused - it moves, with the problems`() {
        moved(filing, isRefused).shouldBeInstanceOf<Refused>().problems shouldBe PROBLEMS
    }

    @Test
    fun `filing and released - too early`() {
        decide(filing, isReleased) shouldBe Decision.TooEarly
    }

    @Test
    fun `accepted - only a release with the same MRN moves it`() {
        decide(accepted, isAccepted) shouldBe Decision.Repeated
        val next = moved(accepted, isReleased).shouldBeInstanceOf<Released>()
        next.releasedAt shouldBe AT
        next.acceptedAt shouldBe accepted.acceptedAt
        conflict(accepted, isAcceptedOtherwise) shouldContain OTHER_MRN.text
        conflict(accepted, isReleasedOtherwise) shouldContain OTHER_MRN.text
        conflict(accepted, isRefused) shouldBe "the office refused it, but it was accepted before"
    }

    @Test
    fun `released - nothing moves it`() {
        decide(released, isAccepted) shouldBe Decision.Repeated
        decide(released, isReleased) shouldBe Decision.Repeated
        conflict(released, isAcceptedOtherwise) shouldContain OTHER_MRN.text
        conflict(released, isReleasedOtherwise) shouldContain OTHER_MRN.text
        conflict(released, isRefused) shouldBe "the office refused it, but it was accepted before"
    }

    @Test
    fun `refused - nothing moves it`() {
        decide(refused, isRefused) shouldBe Decision.Repeated
        decide(refused, isRefused.copy(problems = emptyList())) shouldBe Decision.Repeated
        conflict(refused, isAccepted) shouldBe "the office accepted it, but it was refused before"
        conflict(refused, isReleased) shouldBe "the office released it, but it was refused before"
    }

    @Test
    fun `every open state - the office cannot know it, so each notice is a conflict`() {
        listOf(draft, needsBroker, ready).forEach { open ->
            listOf(isAccepted, isRefused, isReleased).forEach { notice ->
                conflict(open, notice) shouldBe "it was never filed"
            }
        }
    }

    @Test
    fun `a notice for another declaration is an error of the program`() {
        val other = isAccepted.copy(lrn = Lrn(DeclarationId(124)))
        shouldThrow<IllegalArgumentException> { decide(filing, other) }
    }
}
