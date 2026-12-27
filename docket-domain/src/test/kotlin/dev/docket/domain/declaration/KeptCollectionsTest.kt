package dev.docket.domain.declaration

import dev.docket.domain.duty.CODE_A
import dev.docket.domain.duty.DAY
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.Y053
import dev.docket.domain.duty.approval
import dev.docket.domain.duty.baseDuty
import dev.docket.domain.duty.control
import dev.docket.domain.duty.entry
import dev.docket.domain.duty.exampleB
import dev.docket.domain.duty.tariff
import dev.docket.domain.duty.vat
import dev.docket.domain.tariff.DocumentCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

/** A read-only collection of Kotlin can still be changed by the one who made it. A declaration must not notice that. */
class KeptCollectionsTest {
    private val lines = INVOICE.lines.toMutableList()
    private val documents = mutableSetOf(Y053)
    private val problems = PROBLEMS.toMutableList()

    private fun refusedByMoves(): Refused = newDraft(ID, INVOICE.copy(lines = lines))
        .approve(1, approval(CODE_A, documents), TARIFF, DAY)
        .approve(2, APPROVAL_B, TARIFF, DAY)
        .shouldBeInstanceOf<Ready>().file(FILED_AT).refuse(problems)

    @Test
    fun `a filed declaration stays as it is when the caller changes what it gave to the moves`() {
        val made = refusedByMoves()
        lines.clear()
        documents.clear()
        problems.clear()
        made shouldBe refused
    }

    @Test
    fun `the reasons stay as they are when the tariff changes`() {
        val accepted = mutableSetOf(Y053)
        val changing = tariff(entry(CODE_A, baseDuty(60_000), vat(200_000), control(accepted)), exampleB)
        val made = draft.approve(1, approval(CODE_A), changing, DAY)
        accepted.clear()
        made shouldBe needsBroker
    }

    @Test
    fun `a filed declaration stays as it is when the caller changes the row`() {
        val approvals = mutableMapOf(1 to approval(CODE_A, documents), 2 to APPROVAL_B)
        val steps = ASSESSMENT.lines.map { it.steps.toMutableList() }
        val reliefs = ASSESSMENT.lines.map { it.reliefsNotClaimed.toMutableList() }
        val amounts = ASSESSMENT.lines
            .mapIndexed { at, line -> line.copy(steps = steps[at], reliefsNotClaimed = reliefs[at]) }.toMutableList()
        val made = refused.toSnapshot().copy(
            invoice = INVOICE.copy(lines = lines),
            approvals = approvals,
            assessment = ASSESSMENT.copy(lines = amounts),
            problems = problems,
        ).toDeclaration()
        (listOf(lines, documents, amounts, problems) + steps).forEach { it.clear() }
        reliefs.forEach { it += "a relief that nobody found" }
        approvals.clear()
        made shouldBe refused
    }

    @Test
    fun `every state keeps its lines and its codes when the caller changes the row`() {
        listOf(draft, needsBroker, ready, filing, accepted, released, refused).forEach { state ->
            val rowLines = state.invoice.lines.toMutableList()
            val approvals = state.approvals.toMutableMap()
            val row = state.toSnapshot().copy(invoice = INVOICE.copy(lines = rowLines), approvals = approvals)
            val made = row.toDeclaration()
            rowLines.clear()
            approvals.clear()
            withClue(row.state) { made shouldBe state }
        }
    }

    @Test
    fun `the reasons stay as they are when the caller changes the row`() {
        val accepted = mutableSetOf(Y053)
        val reasons = mutableListOf<Reason>(Reason.DocumentMissing(1, "measure 724", accepted))
        val made = needsBroker.toSnapshot().copy(reasons = reasons).toDeclaration()
        accepted.clear()
        reasons.clear()
        made shouldBe needsBroker
    }

    @Test
    fun `a cast does not open the collections of a declaration`() {
        val unclear = draft.approve(1, approval(CODE_A), TARIFF, DAY)
        listOf(refusedByMoves(), refused.toSnapshot().toDeclaration()).forEach { made ->
            made.shouldBeInstanceOf<Refused>()
            val amounts = made.assessment.lines
            val inside = made.approvals.values.map { it.documents } + amounts.map { it.steps } +
                amounts.map { it.reliefsNotClaimed }
            (inside + listOf(made.invoice.lines, amounts, made.problems, made.approvals.entries)).forEach(::staysClosed)
        }
        listOf(unclear, needsBroker.toSnapshot().toDeclaration()).forEach { made ->
            staysClosed(made.shouldBeInstanceOf<NeedsBroker>().reasons)
        }
    }

    /** A set of none or of one is often closed by itself, so these have two. */
    @Test
    fun `a cast does not open a set of documents`() {
        val two = setOf(Y053, DocumentCode("C085"))
        val approved = draft.approve(1, approval(CODE_A, two), TARIFF, DAY)
        staysClosed(approved.approvals.getValue(1).documents)
        val either = tariff(entry(CODE_A, baseDuty(60_000), vat(200_000), control(two)), exampleB)
        val unclear = draft.approve(1, approval(CODE_A), either, DAY).shouldBeInstanceOf<NeedsBroker>()
        staysClosed(unclear.reasons.single().shouldBeInstanceOf<Reason.DocumentMissing>().oneOf)
    }

    private fun staysClosed(collection: Collection<*>) {
        shouldThrow<UnsupportedOperationException> { (collection as MutableCollection<*>).clear() }
    }
}
