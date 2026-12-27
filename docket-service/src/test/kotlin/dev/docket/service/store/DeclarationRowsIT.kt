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
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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
    fun `the error of a broken row names the declaration, and no product text and no person`() {
        val brokenJson = listOf(
            "invoice = jsonb_set(invoice, '{lines,0,description}', '[\"aluminium tubes\"]')",
            "approvals = jsonb_set(approvals, '{1,approvedBy}', '[\"Alex Example\"]')",
        )
        brokenJson.forEach { broken ->
            store(states.accepted)
            jdbc.sql("UPDATE declaration SET $broken").update() shouldBe 1
            val inTheLog = shouldThrow<IllegalStateException> { rows.find(ID) }.stackTraceToString()
            inTheLog shouldContain "declaration 123"
            listOf("alumin", "Alex").forEach { inTheLog shouldNotContain it }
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
