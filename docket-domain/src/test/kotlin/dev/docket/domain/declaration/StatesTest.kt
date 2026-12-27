package dev.docket.domain.declaration

import dev.docket.domain.duty.CODE_A
import dev.docket.domain.duty.CODE_B
import dev.docket.domain.duty.DAY
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.approval
import dev.docket.domain.duty.baseDuty
import dev.docket.domain.duty.entry
import dev.docket.domain.duty.info
import dev.docket.domain.duty.tariff
import dev.docket.domain.duty.vat
import dev.docket.domain.money.Pence
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

class StatesTest {
    @Test
    fun `a new draft has its invoice and no approval`() {
        val new = newDraft(ID, INVOICE)
        new.id shouldBe ID
        new.invoice shouldBe INVOICE
        new.approvals.shouldBeEmpty()
    }

    @Test
    fun `approve gives a draft while another line has no code`() {
        newDraft(ID, INVOICE).approve(2, APPROVAL_B, TARIFF, DAY) shouldBe draft
    }

    @Test
    fun `approve gives a declaration that needs a broker, with every reason`() {
        val withoutDocument = draft.approve(1, approval(CODE_A), TARIFF, DAY)
        withoutDocument shouldBe needsBroker
        withoutDocument.approve(2, approval(CODE_A), TARIFF, DAY).shouldBeInstanceOf<NeedsBroker>().reasons shouldBe
            REASONS + REASONS.map { it.copy(line = 2) }
    }

    /** 1,050 pounds at 6% and at 12%, and then 20% VAT on 1,050 + 63 + 150 and on 1,050 + 126 + 150 pounds. */
    @Test
    fun `approve gives a declaration that is ready, with its amounts`() {
        val approved = draft.approve(1, APPROVAL_A, TARIFF, DAY).shouldBeInstanceOf<Ready>()
        approved.id shouldBe ID
        approved.invoice shouldBe INVOICE
        approved.approvals shouldBe APPROVALS
        approved.assessment.duty shouldBe Pence(18_900)
        approved.assessment.vat shouldBe Pence(51_780)
        approved.assessment.lines.map { it.reliefsNotClaimed } shouldBe
            listOf(listOf("Suspension for ships"), emptyList())
        approved.assessment.on shouldBe DAY
    }

    @Test
    fun `approve again changes the code and the amounts of a declaration that was ready`() {
        val again = ready.approve(1, APPROVAL_B, TARIFF, DAY).shouldBeInstanceOf<Ready>()
        again.approvals shouldBe mapOf(1 to APPROVAL_B, 2 to APPROVAL_B)
        again.assessment.lines.map { it.code } shouldBe listOf(CODE_B, CODE_B)
        again.assessment.duty shouldBe Pence(25_200)
    }

    @Test
    fun `approve again moves between ready and the need for a broker, in both directions`() {
        ready.approve(1, approval(CODE_A), TARIFF, DAY) shouldBe needsBroker
        needsBroker.approve(1, APPROVAL_A, TARIFF, DAY) shouldBe ready
    }

    /** The duty of code B ends on the day, so on the next day the other line has no rate any more. */
    @Test
    fun `approve assesses every line again for the day of the new approval`() {
        val ends = entry(CODE_B, baseDuty(120_000, info("103", until = DAY)), vat(200_000))
        val nextDay = ready.approve(1, APPROVAL_B, tariff(ends), DAY.plusDays(1))
        nextDay.shouldBeInstanceOf<NeedsBroker>().reasons shouldBe
            listOf(Reason.NoSingleBaseDuty(1, 0), Reason.NoSingleBaseDuty(2, 0))
    }

    @Test
    fun `approve assesses again when the same code is approved on a later day`() {
        val later = ready.approve(1, APPROVAL_A, TARIFF, DAY.plusDays(1)).shouldBeInstanceOf<Ready>()
        later.approvals shouldBe APPROVALS
        later.assessment.on shouldBe DAY.plusDays(1)
    }

    @Test
    fun `a line that is not on the invoice cannot be approved`() {
        listOf(0, 3).forEach { line ->
            shouldThrow<IllegalArgumentException> { draft.approve(line, APPROVAL_B, TARIFF, DAY) }
                .message shouldContain "line $line"
        }
    }

    @Test
    fun `file keeps the invoice, the approvals and the assessment`() {
        ready.file(FILED_AT) shouldBe filing
    }

    @Test
    fun `file makes the LRN from the id`() {
        ready.file(FILED_AT).lrn.text shouldBe "DK000000000123"
        Lrn(DeclarationId(1)).text shouldBe "DK000000000001"
        Lrn(DeclarationId(999_999_999_999)).text shouldBe "DK999999999999"
    }

    @Test
    fun `accept adds the MRN and its time, and keeps the rest`() {
        filing.accept(MRN, ACCEPTED_AT) shouldBe accepted
    }

    @Test
    fun `release adds its time, and keeps the rest`() {
        accepted.release(RELEASED_AT) shouldBe released
    }

    @Test
    fun `refuse adds the problems, and keeps the rest`() {
        filing.refuse(PROBLEMS) shouldBe refused
        filing.refuse(emptyList()).problems shouldBe emptyList()
    }

    @Test
    fun `every state after filing has the same LRN`() {
        listOf(filing, accepted, released, refused).map { it.lrn }.distinct() shouldBe listOf(Lrn(ID))
    }

    @Test
    fun `an id has 1 to 12 digits and is above 0`() {
        listOf(1L, 999_999_999_999).forEach { DeclarationId(it).value shouldBe it }
        listOf(-1L, 0, 1_000_000_000_000).forEach { shouldThrow<IllegalArgumentException> { DeclarationId(it) } }
    }

    @Test
    fun `an MRN has 18 capital letters or digits`() {
        MRN.text shouldBe "26GB00000000000009"
        listOf("", "26GB0000000000000", "26GB000000000000099", "26gb00000000000009", "26GB 0000000000009").forEach {
            shouldThrow<IllegalArgumentException> { Mrn(it) }
        }
    }
}
