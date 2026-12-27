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
        rows.insert(newDraft(ID, invoice), REQUEST, ALEX, NOW) shouldBe true
        rows.find(ID)?.declaration?.invoice shouldBe invoice
    }

    @Test
    fun `a change of an older version stores nothing`() {
        store(states.ready)
        val before = rows.find(ID)
        rows.update(Stored(states.draft, version = 1), states.halfApproved, ALEX, NOW) shouldBe false
        rows.find(ID) shouldBe before
        count("history") shouldBe 2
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

    /** As version 2, after a draft with version 1. */
    private fun store(declaration: Declaration) {
        rows.insert(newDraft(ID, INVOICE), REQUEST, ALEX, NOW) shouldBe true
        rows.update(Stored(newDraft(ID, INVOICE), version = 1), declaration, ALEX, NOW) shouldBe true
    }
}
