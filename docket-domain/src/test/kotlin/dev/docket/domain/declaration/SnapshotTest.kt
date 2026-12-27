package dev.docket.domain.declaration

import dev.docket.domain.declaration.State.ACCEPTED
import dev.docket.domain.declaration.State.DRAFT
import dev.docket.domain.declaration.State.FILING
import dev.docket.domain.declaration.State.NEEDS_BROKER
import dev.docket.domain.declaration.State.READY
import dev.docket.domain.declaration.State.REFUSED
import dev.docket.domain.declaration.State.RELEASED
import dev.docket.domain.duty.CODE_B
import dev.docket.domain.duty.approval
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class SnapshotTest {
    private val filed = DeclarationSnapshot(ID, FILING, INVOICE, APPROVALS)
        .copy(assessment = ASSESSMENT, lrn = "DK000000000123", filedAt = FILED_AT)

    /** Every row typed in value by value, so that two mistakes on the way there and back cannot hide each other. */
    private val rows = mapOf(
        draft to DeclarationSnapshot(ID, DRAFT, INVOICE, mapOf(2 to APPROVAL_B)),
        needsBroker to DeclarationSnapshot(ID, NEEDS_BROKER, INVOICE, needsBroker.approvals, reasons = REASONS),
        ready to DeclarationSnapshot(ID, READY, INVOICE, APPROVALS, assessment = ASSESSMENT),
        filing to filed,
        accepted to filed.copy(state = ACCEPTED, mrn = MRN, acceptedAt = ACCEPTED_AT),
        released to
            filed.copy(state = RELEASED, mrn = MRN, acceptedAt = ACCEPTED_AT, releasedAt = RELEASED_AT),
        refused to filed.copy(state = REFUSED, problems = PROBLEMS),
    )

    @Test
    fun `every state survives the way to a snapshot and back`() {
        rows.values.map { it.state } shouldBe State.entries
        rows.forEach { (declaration, row) ->
            withClue(row.state) {
                declaration.toSnapshot() shouldBe row
                row.toDeclaration() shouldBe declaration
            }
        }
    }

    /** A value that only some states have, with a way to leave it out and a way to fill it in. */
    private class Column(
        val name: String,
        val without: (DeclarationSnapshot) -> DeclarationSnapshot,
        val with: (DeclarationSnapshot) -> DeclarationSnapshot,
    )

    private val columns = listOf(
        Column("reasons", { it.copy(reasons = null) }, { it.copy(reasons = REASONS) }),
        Column("assessment", { it.copy(assessment = null) }, { it.copy(assessment = ASSESSMENT) }),
        Column("lrn", { it.copy(lrn = null) }, { it.copy(lrn = "DK000000000123") }),
        Column("filedAt", { it.copy(filedAt = null) }, { it.copy(filedAt = FILED_AT) }),
        Column("mrn", { it.copy(mrn = null) }, { it.copy(mrn = MRN) }),
        Column("acceptedAt", { it.copy(acceptedAt = null) }, { it.copy(acceptedAt = ACCEPTED_AT) }),
        Column("releasedAt", { it.copy(releasedAt = null) }, { it.copy(releasedAt = RELEASED_AT) }),
        Column("problems", { it.copy(problems = null) }, { it.copy(problems = PROBLEMS) }),
    )

    @Test
    fun `a value that is missing or that the state does not have is refused`() {
        rows.values.forEach { row ->
            columns.forEach { column ->
                val without = column.without(row)
                val wrong = if (without == row) column.with(row) else without
                withClue("${row.state} ${column.name}") {
                    val message = shouldThrow<IllegalArgumentException> { wrong.toDeclaration() }.message
                    message shouldContain "declaration 123 is ${row.state}"
                    message shouldContain column.name
                }
            }
        }
    }

    @Test
    fun `the LRN of another declaration is refused`() {
        shouldThrow<IllegalArgumentException> { filed.copy(lrn = "DK000000000124").toDeclaration() }
            .message shouldContain "lrn"
    }

    @Test
    fun `a draft with a code for every line, or another state without one, is refused`() {
        rows.values.forEach { row ->
            val approvals = if (row.state == DRAFT) APPROVALS else row.approvals - 1
            withClue(row.state) {
                shouldThrow<IllegalArgumentException> { row.copy(approvals = approvals).toDeclaration() }
                    .message shouldContain "approvals"
            }
        }
    }

    @Test
    fun `an approval for a line that is not on the invoice is refused`() {
        rows.values.forEach { row ->
            val approvals = row.approvals + (3 to APPROVAL_B)
            withClue(row.state) {
                shouldThrow<IllegalArgumentException> { row.copy(approvals = approvals).toDeclaration() }
                    .message shouldContain "approvals"
            }
        }
    }

    @Test
    fun `an assessment of other codes or of other lines is refused`() {
        val otherCode = APPROVALS + (1 to approval(CODE_B))
        val oneLine = ASSESSMENT.copy(lines = ASSESSMENT.lines.take(1))
        val otherNumbers = ASSESSMENT.copy(lines = ASSESSMENT.lines.map { it.copy(line = it.line + 1) })
        listOf(READY, FILING, ACCEPTED, RELEASED, REFUSED).forEach { state ->
            val row = rows.values.single { it.state == state }
            val wrongAmounts = listOf(oneLine, otherNumbers).map { row.copy(assessment = it) }
            withClue(state) {
                (wrongAmounts + row.copy(approvals = otherCode)).forEach { wrong ->
                    shouldThrow<IllegalArgumentException> { wrong.toDeclaration() }.message shouldContain "assessment"
                }
            }
        }
    }

    @Test
    fun `a declaration that needs a broker has at least one reason`() {
        shouldThrow<IllegalArgumentException> {
            rows.getValue(needsBroker).copy(reasons = emptyList()).toDeclaration()
        }.message shouldContain "reasons"
    }
}
