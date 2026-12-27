package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Sent
import dev.docket.domain.duty.Approval
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class ApproveIT : StoreIT() {
    @Test
    fun `each approval is stored with a new version and the name of the person`() {
        val id = created()
        clock.time = NOW.plusSeconds(60)
        approve(id, 2, APPROVE_GARMENTS) shouldBe store.find(id)
        clock.time = NOW.plusSeconds(120)
        approve(id, 1, Approval(TUBES, emptySet(), "Alex Example")).shouldBeInstanceOf<NeedsBroker>() shouldBe
            store.find(id)
        approve(id, 1, APPROVE_TUBES).shouldBeInstanceOf<Ready>() shouldBe store.find(id)
        history(id) shouldBe listOf(
            Change(1, "DRAFT", "Alex Example", NOW),
            Change(2, "DRAFT", "Kim Sample", NOW.plusSeconds(60)),
            Change(3, "NEEDS_BROKER", "Alex Example", NOW.plusSeconds(120)),
            Change(4, "READY", "Alex Example", NOW.plusSeconds(120)),
        )
        version(id) shouldBe 4
    }

    @Test
    fun `an approval is not stored when its history row fails`() {
        val id = created()
        val before = store.find(id)
        plantError("TRIGGER planted BEFORE INSERT ON history")
        failsAsPlanted { store.approve(id, 1, APPROVE_TUBES) }
        store.find(id) shouldBe before
        version(id) shouldBe 1
        count("history") shouldBe 1
    }

    @Test
    fun `the assessment is of the day in UTC`() {
        val id = created()
        approve(id, 2, APPROVE_GARMENTS)
        clock.time = Instant.parse("2026-12-27T23:59:59Z")
        approve(id, 1, APPROVE_TUBES).shouldBeInstanceOf<Ready>().assessment.on shouldBe LocalDate.of(2026, 12, 27)
    }

    @Test
    fun `two people change the same declaration and one of them gets nothing stored`() {
        val id = created()
        approve(id, 1, APPROVE_TUBES)
        whileAssessing = {
            whileAssessing = {}
            elsewhere { approve(id, 2, APPROVE_GARMENTS) }
        }
        val tooLate = Approval(GARMENTS, emptySet(), "Alex Example")
        store.approve(id, 2, tooLate) shouldBe ApproveResult.ChangedMeanwhile
        store.find(id)?.approvals shouldBe mapOf(1 to APPROVE_TUBES, 2 to APPROVE_GARMENTS)
        history(id).map { it.actor } shouldBe listOf("Alex Example", "Alex Example", "Kim Sample")
        version(id) shouldBe 3
    }

    @Test
    fun `an approval after filing changes nothing`() {
        val id = ready()
        val filing = store.file(id, TOTAL, ALEX).shouldBeInstanceOf<FileResult.Filed>().filing
        store.approve(id, 1, APPROVE_TUBES) shouldBe ApproveResult.AlreadyFiled(filing)
        store.find(id).shouldBeInstanceOf<Sent>() shouldBe filing
        count("history") shouldBe 4
    }

    @Test
    fun `a line or a declaration that does not exist is named, and nothing is stored`() {
        val id = created()
        store.approve(id, 3, APPROVE_TUBES) shouldBe ApproveResult.NoSuchLine
        store.approve(DeclarationId(99), 1, APPROVE_TUBES) shouldBe ApproveResult.NoDeclaration
        version(id) shouldBe 1
        count("history") shouldBe 1
    }
}
