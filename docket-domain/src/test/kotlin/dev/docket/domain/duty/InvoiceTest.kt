package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class InvoiceTest {
    @Test
    fun `an invoice has 1 to 99 lines`() {
        shouldNotThrowAny { invoice(*Array(99) { line(it + 1, 100) }) }
        shouldThrow<IllegalArgumentException> { invoice() }
        shouldThrow<IllegalArgumentException> { invoice(*Array(100) { line(it + 1, 100) }) }
    }

    @Test
    fun `the lines are numbered from 1 in order`() {
        shouldThrow<IllegalArgumentException> { invoice(line(0, 100)) }
        shouldThrow<IllegalArgumentException> { invoice(line(1, 100), line(1, 100)) }
        shouldThrow<IllegalArgumentException> { invoice(line(2, 100), line(1, 100)) }
    }

    @Test
    fun `the value of a line is at least 1 penny`() {
        shouldNotThrowAny { line(1, 1) }
        shouldThrow<IllegalArgumentException> { line(1, 0) }
    }

    @Test
    fun `all lines together stay within 10 million pounds`() {
        shouldNotThrowAny { invoice(line(1, 999_999_999), line(2, 1)) }
        shouldThrow<IllegalArgumentException> { invoice(line(1, 999_999_999), line(2, 2)) }
    }

    @Test
    fun `the text of a line has 1 to 300 characters`() {
        shouldNotThrowAny { InvoiceLine(1, "x".repeat(300), Pence(100), US) }
        shouldThrow<IllegalArgumentException> { InvoiceLine(1, "", Pence(100), US) }
        shouldThrow<IllegalArgumentException> { InvoiceLine(1, "x".repeat(301), Pence(100), US) }
    }

    @Test
    fun `an invoice has a reference with 1 to 64 characters, not only blanks`() {
        val valid = invoice(line(1, 100))
        shouldNotThrowAny { valid.copy(reference = "x".repeat(64)) }
        listOf("", " \t", "x".repeat(65)).forEach { reference ->
            shouldThrow<IllegalArgumentException> { valid.copy(reference = reference) }.message shouldBe
                "the reference of the invoice needs 1 to 64 characters, not only blanks"
        }
    }

    @Test
    fun `an approval has the name of a person with 1 to 64 characters`() {
        shouldNotThrowAny { Approval(CODE_A, emptySet(), "x".repeat(64)) }
        shouldThrow<IllegalArgumentException> { Approval(CODE_A, emptySet(), " ") }
        shouldThrow<IllegalArgumentException> { Approval(CODE_A, emptySet(), "x".repeat(65)) }
    }

    @Test
    fun `no text has the character that PostgreSQL cannot keep`() {
        val valid = invoice(line(1, 100))
        shouldThrow<IllegalArgumentException> { valid.copy(reference = "INV\u0000") }
        shouldThrow<IllegalArgumentException> { valid.lines.single().copy(description = "tubes\u0000") }
        shouldThrow<IllegalArgumentException> { Approval(CODE_A, emptySet(), "Alex\u0000") }.message shouldBe
            "the name of the person has a character that cannot be stored"
    }

    @Test
    fun `no text has half of a surrogate pair`() {
        val valid = invoice(line(1, 100))
        shouldNotThrowAny { valid.copy(reference = "INV \uD83D\uDCE6") }
        shouldThrow<IllegalArgumentException> { valid.copy(reference = "INV \uD83D") }
        shouldThrow<IllegalArgumentException> { valid.lines.single().copy(description = "\uDCE6 tubes") }
        shouldThrow<IllegalArgumentException> { Approval(CODE_A, emptySet(), "Alex \uD83D") }
    }

    @Test
    fun `nobody has the name of the office, because the history could not tell them apart`() {
        listOf("office", "Office", "OFFICE", " office\t", "\u00A0office").forEach { name ->
            shouldThrow<IllegalArgumentException> { requirePersonName(name) }
            shouldThrow<IllegalArgumentException> { approval(CODE_A).copy(approvedBy = name) }
        }
        listOf("Office Manager", "officer", "Alex Office").forEach { shouldNotThrowAny { requirePersonName(it) } }
    }
}
