package dev.docket.service.proof

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.toDeclaration
import dev.docket.domain.declaration.toSnapshot
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.domain.money.Pence
import dev.docket.office.FilingLine
import dev.docket.office.Incident
import dev.docket.service.store.APPROVE_GARMENTS
import dev.docket.service.store.APPROVE_TUBES
import dev.docket.service.store.Change
import dev.docket.service.store.EachState
import dev.docket.service.store.INVOICE
import dev.docket.service.store.NOW
import dev.docket.service.store.Stored
import dev.docket.service.store.TARIFF
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import dev.docket.office.Filing as Booked

private const val OPEN = "Alex Example"

/** One sound result of a round, and one planted error after the other. The amounts were typed in by hand. */
class AuditTest {
    private val needsBroker = EachState(DeclarationId(1)).needsBroker
    private val released = EachState(DeclarationId(2)).released
    private val refused = EachState(DeclarationId(3)).refused
    private val withPerson = EachState(DeclarationId(4)).filing

    private val approvals = mapOf(1 to APPROVE_TUBES, 2 to APPROVE_GARMENTS)
    private val withoutDocuments = approvals + (1 to APPROVE_TUBES.copy(documents = emptySet()))

    private val sound = Evidence(
        told = listOf(
            Told(DeclarationId(1), INVOICE, withoutDocuments, filedTotal = null),
            Told(DeclarationId(2), INVOICE, approvals, Pence(303_120)),
            Told(DeclarationId(3), INVOICE, approvals, Pence(303_120)),
            Told(DeclarationId(4), INVOICE, approvals, Pence(303_120)),
        ),
        declarations = listOf(needsBroker, released, refused, withPerson).map { Stored(it, versionOf(it)) },
        orders = listOf(
            OrderEvidence("DK000000000002", booked("DK000000000002"), "RECEIVED"),
            OrderEvidence("DK000000000003", booked("DK000000000003"), "RECEIVED"),
            OrderEvidence("DK000000000004", booked("DK000000000004"), "WITH_PERSON"),
        ),
        books = listOf(booked("DK000000000003"), booked("DK000000000002")),
        history = mapOf(
            DeclarationId(1) to history("DRAFT", "DRAFT", "NEEDS_BROKER"),
            DeclarationId(2) to history("DRAFT", "DRAFT", "READY", "FILING", "ACCEPTED", "RELEASED"),
            DeclarationId(3) to history("DRAFT", "NEEDS_BROKER", "READY", "FILING", "REFUSED"),
            DeclarationId(4) to history("DRAFT", "DRAFT", "READY", "FILING"),
        ),
        notices = listOf(NoticeEvidence("n-1", "APPLIED"), NoticeEvidence("n-2", "REPEATED")),
        seen = listOf(
            Seen("DK000000000002", Incident.ANSWER_LOST),
            Seen("DK000000000003", Incident.SLOW),
            Seen("DK000000000003", Incident.COPY_REFUSED),
        ),
    )

    private fun versionOf(declaration: Declaration) = when (declaration) {
        is Released -> 6
        is Accepted -> 5
        is Refused -> 5
        is Filing -> 4
        is Draft, is NeedsBroker, is Ready -> 3
    }

    private fun history(vararg states: String) =
        states.mapIndexed { index, state -> Change(index + 1, state, OPEN, NOW) }

    /** What the office must have for the invoice of SPEC.md 3.4. */
    private fun booked(lrn: String, duty: Long = 75_600) = Booked(
        lrn = lrn,
        reference = "INV-7",
        dutyPence = duty,
        vatPence = 227_520,
        lines = listOf(
            FilingLine(1, "7612100000", "US", listOf("Y053"), 840_000, 50_400, 180_000),
            FilingLine(2, "6113009000", "US", emptyList(), 210_000, 25_200, 47_520),
        ),
    )

    private fun audit(evidence: Evidence): List<Finding> = Audit(evidence, TARIFF).findings()

    private fun Evidence.withDeclaration(changed: Declaration) = copy(
        declarations = declarations.map { if (it.declaration.id == changed.id) it.copy(declaration = changed) else it },
    )

    private fun Evidence.withHistory(id: Long, vararg states: String) =
        copy(history = history + (DeclarationId(id) to history(*states)))

    /** As many versions as states, so that only the moves can be wrong. */
    private fun Evidence.withMoves(id: Long, vararg states: String) = withHistory(id, *states).copy(
        declarations = declarations.map { if (it.declaration.id.value == id) it.copy(version = states.size) else it },
    )

    /** The planted error leads to exactly this check, and the text names what a person must look at. */
    private fun isFound(check: Check, name: String, evidence: Evidence) {
        val findings = audit(evidence)
        withClue("$name: $findings") {
            findings.map { it.check }.distinct() shouldBe listOf(check)
            findings.any { name in it.text } shouldBe true
        }
    }

    @Test
    fun `a sound result has no finding`() {
        audit(sound) shouldBe emptyList()
    }

    @Test
    fun `A1 - a filed declaration without its order, or an order with other amounts`() {
        isFound(Check.A1, "DK000000000002", sound.copy(orders = sound.orders.drop(1)))
        isFound(Check.A1, "DK000000000002", sound.copy(orders = sound.orders + sound.orders.first()))
        val other = sound.orders.first().copy(body = booked("DK000000000002", duty = 75_601))
        isFound(Check.A1, "DK000000000002", sound.copy(orders = listOf(other) + sound.orders.drop(1)))
        val ofNobody = OrderEvidence("DK000000000001", booked("DK000000000001"), "WAITING")
        isFound(Check.A1, "DK000000000001", sound.copy(orders = sound.orders + ofNobody))
    }

    @Test
    fun `A2 - an entry that comes twice, belongs to nobody or has other amounts`() {
        isFound(Check.A2, "DK000000000003", sound.copy(books = sound.books + booked("DK000000000003")))
        isFound(Check.A2, "DK000000000099", sound.copy(books = sound.books + booked("DK000000000099")))
        isFound(Check.A2, "DK000000000001", sound.copy(books = sound.books + booked("DK000000000001")))
        val other = booked("DK000000000002", duty = 1)
        isFound(Check.A2, "DK000000000002", sound.copy(books = sound.books.take(1) + other))
    }

    @Test
    fun `A3 - a filed declaration that got lost on its way`() {
        fun withStatus(status: String) =
            sound.copy(orders = sound.orders.dropLast(1) + sound.orders.last().copy(status = status))
        isFound(Check.A3, "DK000000000004", withStatus("WAITING"))
        isFound(Check.A3, "DK000000000004", withStatus("RECEIVED"))
        // The office has it, so no person needs to look, and its notices must have come.
        isFound(Check.A3, "DK000000000004", sound.copy(books = sound.books + booked("DK000000000004")))
        // Its last notice never came.
        val accepted = Stored(EachState(DeclarationId(2)).accepted, versionOf(EachState(DeclarationId(2)).accepted))
        val stopped = sound.copy(declarations = sound.declarations.filterNot { it.declaration == released } + accepted)
        val history = arrayOf("DRAFT", "DRAFT", "READY", "FILING", "ACCEPTED")
        isFound(Check.A3, "DK000000000002", stopped.withHistory(2, *history))
        // It ended well, and the office knows nothing of it.
        isFound(Check.A3, "DK000000000002", sound.copy(books = sound.books.take(1)))
    }

    /** The first line of declaration 3, changed after it was assessed. */
    private fun withLine(change: (LineAssessment) -> LineAssessment): Evidence {
        val row = refused.toSnapshot()
        val assessment = checkNotNull(row.assessment)
        val lines = listOf(change(assessment.lines.first())) + assessment.lines.drop(1)
        return sound.withDeclaration(row.copy(assessment = assessment.copy(lines = lines)).toDeclaration())
    }

    @Test
    fun `A4 - an assessment that does not come out again, or steps that lead to another amount`() {
        isFound(Check.A4, "declaration 3", withLine { it.copy(reliefsNotClaimed = listOf("planted")) })
        val customs = listOf("Value", "Share of transport", "Customs value", "Duty")
        val vat = listOf("Share of costs after the border", "VAT value", "VAT")
        (customs + vat).forEach { label ->
            val steps = withLine { line ->
                line.steps.count { it.label == label } shouldBe 1
                line.copy(steps = line.steps.map { if (it.label == label) it.copy(amount = Pence(1)) else it })
            }
            withClue(label) {
                audit(steps).map { it.text } shouldContain
                    "the steps of line 1 of declaration 3 do not lead to its amounts"
            }
        }
    }

    @Test
    fun `A4 - other reasons for a person, or a declaration that should be further on its way`() {
        val row = needsBroker.toSnapshot()
        val other = row.copy(reasons = listOf(Reason.CodeNotFound(1))).toDeclaration()
        isFound(Check.A4, "declaration 1", sound.withDeclaration(other))
        val withDocuments = sound.withTold(1) { it.copy(approvals = approvals) }
        val stillWithPerson = row.copy(approvals = approvals).toDeclaration()
        isFound(Check.A4, "declaration 1", withDocuments.withDeclaration(stillWithPerson))
        val draft = EachState(DeclarationId(1)).draft.toSnapshot().copy(approvals = approvals).toDeclaration()
        val stillDraft = withDocuments.withDeclaration(draft).withHistory(1, "DRAFT", "DRAFT", "DRAFT")
        isFound(Check.A4, "declaration 1", stillDraft)
    }

    @Test
    fun `A5 - a history with a hole, a wrong start, a move that is not allowed or another end`() {
        val gap = sound.history.getValue(DeclarationId(2)).filterNot { it.version == 2 }
        isFound(Check.A5, "declaration 2", sound.copy(history = sound.history + (DeclarationId(2) to gap)))
        isFound(Check.A5, "declaration 1", sound.withHistory(1, "READY", "DRAFT", "NEEDS_BROKER"))
        isFound(Check.A5, "declaration 1", sound.withHistory(1, "DRAFT", "NEEDS_BROKER", "DRAFT"))
        isFound(Check.A5, "declaration 1", sound.withHistory(1, "DRAFT", "NEEDS_BROKER"))
        isFound(Check.A5, "declaration 1", sound.copy(history = sound.history - DeclarationId(1)))
        listOf(
            listOf("DRAFT", "DRAFT", "NEEDS_BROKER", "FILING", "ACCEPTED", "RELEASED"),
            listOf("DRAFT", "READY", "FILING", "READY", "ACCEPTED", "RELEASED"),
            listOf("DRAFT", "READY", "FILING", "ACCEPTED", "REFUSED", "RELEASED"),
            listOf("DRAFT", "DRAFT", "DRAFT", "READY", "FILING", "RELEASED"),
        ).forEach { isFound(Check.A5, "declaration 2", sound.withHistory(2, *it.toTypedArray())) }
    }

    @Test
    fun `A5 - each move that is not allowed, alone in its history`() {
        listOf(
            listOf("DRAFT", "FILING", "REFUSED"),
            listOf("DRAFT", "NEEDS_BROKER", "FILING", "REFUSED"),
            listOf("DRAFT", "READY", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "FILING", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "DRAFT", "READY", "FILING", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "NEEDS_BROKER", "READY", "FILING", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "READY", "FILING", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "ACCEPTED", "REFUSED"),
            listOf("DRAFT", "READY", "FILING", "REFUSED", "REFUSED"),
        ).forEach { isFound(Check.A5, "declaration 3", sound.withMoves(3, *it.toTypedArray())) }
        listOf(
            listOf("DRAFT", "READY", "ACCEPTED", "RELEASED"),
            listOf("DRAFT", "READY", "FILING", "RELEASED"),
            listOf("DRAFT", "READY", "FILING", "ACCEPTED", "ACCEPTED", "RELEASED"),
            listOf("DRAFT", "READY", "FILING", "ACCEPTED", "RELEASED", "RELEASED"),
        ).forEach { isFound(Check.A5, "declaration 2", sound.withMoves(2, *it.toTypedArray())) }
    }

    @Test
    fun `A6 - a notice that still waits, or one that did not fit`() {
        listOf("WAITING", "CONFLICT").forEach { status ->
            isFound(Check.A6, "n-3", sound.copy(notices = sound.notices + NoticeEvidence("n-3", status)))
        }
    }

    private fun Evidence.withTold(id: Long, change: (Told) -> Told) =
        copy(told = told.map { if (it.id == DeclarationId(id)) change(it) else it })

    @Test
    fun `A7 - a filing that the caller heard of and nobody stored`() {
        val id = DeclarationId(5)
        val heard = sound.copy(told = sound.told + Told(id, INVOICE, approvals, Pence(303_120)))
        isFound(Check.A7, "declaration 5 is not stored", heard)
        val stillReady = heard.copy(declarations = sound.declarations + Stored(EachState(id).ready, version = 3))
        isFound(Check.A7, "declaration 5 is READY", stillReady.withHistory(5, "DRAFT", "DRAFT", "READY"))
    }

    @Test
    fun `A7 - a declaration that says something else than its caller`() {
        isFound(Check.A7, "declaration 1", sound.copy(told = sound.told.drop(1)))
        isFound(Check.A7, "declaration 2 is RELEASED", sound.withTold(2) { it.copy(filedTotal = null) })
        isFound(Check.A7, "declaration 2", sound.withTold(2) { it.copy(filedTotal = Pence(303_121)) })
        val other = INVOICE.copy(transportToBorder = Pence(0))
        isFound(Check.A7, "declaration 2", sound.withTold(2) { it.copy(invoice = other) })
        isFound(Check.A7, "declaration 2", sound.withTold(2) { it.copy(approvals = withoutDocuments) })
    }

    @Test
    fun `A7 - one declaration for two callers`() {
        val other = sound.told.first().copy(invoice = INVOICE.copy(reference = "INV-8"))
        isFound(Check.A7, "declaration 1", sound.copy(told = listOf(other) + sound.told))
    }

    @Test
    fun `A8 - a second copy of a declaration without a slow request`() {
        val copy = Seen("DK000000000002", Incident.COPY_REFUSED)
        isFound(Check.A8, "DK000000000002", sound.copy(seen = sound.seen + copy))
    }
}
