package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.Origin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

private val ID = DeclarationId(123)
private val REQUEST = RequestId("r-1")

class DeclarationRowsIT : DatabaseIT() {
    private val rows = DeclarationRows(jdbc)
    private val states = EachState(ID)

    @Test
    fun `every state comes back equal`() {
        states.all.forEach { declaration ->
            withClue(declaration) {
                store(declaration)
                rows.find(ID) shouldBe Stored(declaration, version = 2)
                rows.find(REQUEST) shouldBe Stored(declaration, version = 2)
            }
            emptyTables()
        }
    }

    @Test
    fun `a text comes back with every character`() {
        val text = "Tüben \"8 mm\", 鋁管 \uD83D\uDCE6 \\u0041 :name ?\n\t'); DROP TABLE history; --"
        val invoice = INVOICE.copy(reference = text, lines = listOf(InvoiceLine(1, text, Pence(1), Origin("CN"))))
        inTransaction { rows.insert(newDraft(ID, invoice), REQUEST, ALEX, NOW) } shouldBe true
        rows.find(ID)?.declaration?.invoice shouldBe invoice
    }

    @Test
    fun `a change of an older version stores nothing`() {
        store(states.ready)
        val before = rows.find(ID)
        inTransaction { rows.update(Stored(states.draft, version = 1), states.halfApproved, ALEX, NOW) } shouldBe false
        rows.find(ID) shouldBe before
        count("history") shouldBe 2
    }

    @Test
    fun `a change that belongs to another declaration is an error of the program`() {
        store(states.ready)
        val other = EachState(DeclarationId(124)).filing
        shouldThrow<IllegalStateException> {
            inTransaction { rows.update(Stored(states.ready, version = 2), other, ALEX, NOW) }
        }
        count("history") shouldBe 2
    }

    @Test
    fun `nothing is written outside a transaction`() {
        shouldThrow<IllegalStateException> { rows.insert(newDraft(ID, INVOICE), REQUEST, ALEX, NOW) }
        count("declaration") shouldBe 0
        store(states.ready)
        val before = rows.find(ID)
        shouldThrow<IllegalStateException> { rows.update(Stored(states.ready, 2), states.filing, ALEX, NOW) }
        rows.find(ID) shouldBe before
    }

    @Test
    fun `what is not stored is not found`() {
        rows.find(ID) shouldBe null
        rows.find(REQUEST) shouldBe null
    }

    @Test
    fun `a wrong value in a row is an error of the program, and never a declaration`() {
        val wrongValues = listOf(
            "mrn = '26gb00000000000009'",
            "lrn = 'DK000000000124'",
            "invoice = '{}'",
            "approvals = '{\"1\": 5}'",
            "assessment = jsonb_set(assessment, '{on}', '\"yesterday\"')",
            "approvals = approvals - '1'",
        )
        wrongValues.forEach { wrong ->
            store(states.accepted)
            jdbc.sql("UPDATE declaration SET $wrong").update() shouldBe 1
            withClue(wrong) { shouldThrow<IllegalStateException> { rows.find(ID) } }
            emptyTables()
        }
    }

    @Test
    fun `the error of a wrong value names the declaration and the column, and quotes nothing`() {
        val wrongValues = listOf(
            Triple(states.accepted, "invoice", """jsonb_set(invoice, '{lines,0,description}', '["aluminium"]')"""),
            Triple(states.accepted, "invoice", """jsonb_set(invoice, '{lines,0,origin}', '"aluminium tubes"')"""),
            Triple(states.accepted, "invoice", "jsonb_set(invoice, '{transportToBorderPence}', '-5')"),
            Triple(states.accepted, "approvals", """jsonb_set(approvals, '{1,approvedBy}', '["Alex Example"]')"""),
            Triple(states.accepted, "approvals", """jsonb_set(approvals, '{1,code}', '"Alex Example"')"""),
            Triple(states.accepted, "assessment", """jsonb_set(assessment, '{on}', '"Alex Example"')"""),
            Triple(states.accepted, "assessment", "jsonb_set(assessment, '{lines,0,dutyPence}', '-5')"),
            Triple(states.accepted, "mrn", "'26gb00000000000009'"),
            Triple(states.needsBroker, "reasons", """'[{"type":"Alex Example","line":1}]'"""),
            Triple(states.needsBroker, "reasons", "jsonb_set(reasons, '{0,oneOf}', '[\"Alex Example\"]')"),
            Triple(states.refused, "problems", """'[{"Alex Example":1}]'"""),
        )
        wrongValues.forEach { (declaration, column, value) ->
            store(declaration)
            jdbc.sql("UPDATE declaration SET $column = $value").update() shouldBe 1
            withClue(value) {
                val thrown = shouldThrow<IllegalStateException> { rows.find(ID) }
                thrown.message shouldBe "the column $column of declaration 123 cannot be read"
                thrown.cause shouldBe null
            }
            emptyTables()
        }
    }

    /** As version 2, after a draft with version 1. */
    private fun store(declaration: Declaration) {
        inTransaction { rows.insert(newDraft(ID, INVOICE), REQUEST, ALEX, NOW) } shouldBe true
        inTransaction { rows.update(Stored(newDraft(ID, INVOICE), 1), declaration, ALEX, NOW) } shouldBe true
    }

    private fun inTransaction(change: () -> Boolean): Boolean? = transactions.execute { change() }
}
