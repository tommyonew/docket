package dev.docket.service.store

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.postgresql.util.PSQLException
import org.springframework.dao.DataIntegrityViolationException

/** The columns of a row, each with its value as SQL. A column that is not named stays empty. */
private typealias Row = Map<String, String>

private const val AT = "'2026-12-27T10:00:00Z'"
private val DRAFT: Row =
    mapOf("id" to "1", "request_id" to "'r-1'", "state" to "'DRAFT'", "version" to "1") +
        mapOf("invoice" to "'{}'", "approvals" to "'{}'")
private val NEEDS_BROKER = DRAFT + mapOf("state" to "'NEEDS_BROKER'", "reasons" to "'[]'")
private val READY = DRAFT + mapOf("state" to "'READY'", "assessment" to "'{}'")
private val FILING = READY + mapOf("state" to "'FILING'", "lrn" to "'DK000000000001'", "filed_at" to AT)
private val ACCEPTED =
    FILING + mapOf("state" to "'ACCEPTED'", "mrn" to "'26GB00000000000009'", "accepted_at" to AT)
private val RELEASED = ACCEPTED + mapOf("state" to "'RELEASED'", "released_at" to AT)
private val REFUSED = FILING + mapOf("state" to "'REFUSED'", "problems" to "'[]'")

/** Each wrong row breaks one rule and no other. */
class SchemaIT : DatabaseIT() {
    @Test
    fun `a right row of each state is stored`() {
        listOf(DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, RELEASED, REFUSED).forEach { row ->
            insert(row)
            count("declaration") shouldBe 1
            emptyTables()
        }
    }

    @Test
    fun `an id is between 1 and 999999999999`() {
        insert(DRAFT + ("id" to "999999999999"))
        emptyTables()
        ruleAgainst(DRAFT + ("id" to "0")) shouldStartWith "CHECK (((id >= 1) AND (id <= '999999999999'"
        ruleAgainst(DRAFT + ("id" to "1000000000000")) shouldStartWith "CHECK (((id >= 1) AND (id <= '999999999999'"
    }

    @Test
    fun `there is no eighth state`() {
        ruleAgainst(DRAFT + ("state" to "'CLOSED'")) shouldStartWith "CHECK (((state)::text = ANY ("
    }

    @Test
    fun `a version is more than 0`() {
        ruleAgainst(DRAFT + ("version" to "0")) shouldBe "CHECK ((version > 0))"
    }

    @Test
    fun `reasons belong to a declaration that needs a broker, and to no other`() {
        val rule = "CHECK (((reasons IS NOT NULL) = "
        ruleAgainst(NEEDS_BROKER - "reasons") shouldStartWith rule
        ruleAgainst(DRAFT + ("reasons" to "'[]'")) shouldStartWith rule
        ruleAgainst(READY + ("reasons" to "'[]'")) shouldStartWith rule
    }

    @Test
    fun `an assessment belongs to every state from ready on`() {
        val rule = "CHECK (((assessment IS NOT NULL) = "
        listOf(READY, FILING, ACCEPTED, RELEASED, REFUSED).forEach {
            ruleAgainst(it - "assessment") shouldStartWith rule
        }
        listOf(DRAFT, NEEDS_BROKER).forEach { ruleAgainst(it + ("assessment" to "'{}'")) shouldStartWith rule }
    }

    @Test
    fun `an LRN belongs to every state from filing on`() {
        val rule = "CHECK (((lrn IS NOT NULL) = "
        listOf(FILING, ACCEPTED, RELEASED, REFUSED).forEach {
            ruleAgainst(it - "lrn" - "filed_at") shouldStartWith rule
        }
        val filed = mapOf("lrn" to "'DK000000000001'", "filed_at" to AT)
        listOf(DRAFT, NEEDS_BROKER, READY).forEach { ruleAgainst(it + filed) shouldStartWith rule }
    }

    @Test
    fun `the time of filing comes with the LRN`() {
        val rule = "CHECK (((filed_at IS NOT NULL) = "
        ruleAgainst(FILING - "filed_at") shouldStartWith rule
        ruleAgainst(READY + ("filed_at" to AT)) shouldStartWith rule
    }

    @Test
    fun `an MRN belongs to accepted and released`() {
        val rule = "CHECK (((mrn IS NOT NULL) = "
        listOf(ACCEPTED, RELEASED).forEach { ruleAgainst(it - "mrn" - "accepted_at") shouldStartWith rule }
        val accepted = mapOf("mrn" to "'26GB00000000000009'", "accepted_at" to AT)
        listOf(DRAFT, NEEDS_BROKER, READY, FILING, REFUSED).forEach {
            ruleAgainst(it + accepted) shouldStartWith rule
        }
    }

    @Test
    fun `the time of accepting comes with the MRN`() {
        val rule = "CHECK (((accepted_at IS NOT NULL) = "
        ruleAgainst(ACCEPTED - "accepted_at") shouldStartWith rule
        ruleAgainst(FILING + ("accepted_at" to AT)) shouldStartWith rule
    }

    @Test
    fun `the time of the release belongs to released`() {
        val rule = "CHECK (((released_at IS NOT NULL) = "
        ruleAgainst(RELEASED - "released_at") shouldStartWith rule
        listOf(DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, REFUSED).forEach {
            ruleAgainst(it + ("released_at" to AT)) shouldStartWith rule
        }
    }

    @Test
    fun `problems belong to refused`() {
        val rule = "CHECK (((problems IS NOT NULL) = "
        ruleAgainst(REFUSED - "problems") shouldStartWith rule
        listOf(DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, RELEASED).forEach {
            ruleAgainst(it + ("problems" to "'[]'")) shouldStartWith rule
        }
    }

    @Test
    fun `two declarations never share a request id, an LRN or an MRN`() {
        insert(ACCEPTED)
        val other = ACCEPTED + mapOf("id" to "2", "request_id" to "'r-2'") +
            mapOf("lrn" to "'DK000000000002'", "mrn" to "'26GB00000000000010'")
        listOf("request_id", "lrn", "mrn").forEach { column ->
            ruleAgainst(other + (column to ACCEPTED.getValue(column)), stored = 1) shouldBe "UNIQUE ($column)"
        }
        insert(other)
    }

    /** Tries to store the row, and gives the rule of the schema that refused it. */
    private fun ruleAgainst(row: Row, stored: Int = 0): String {
        val refused = shouldThrow<DataIntegrityViolationException> { insert(row) }
        count("declaration") shouldBe stored
        val name = refused.cause.shouldBeInstanceOf<PSQLException>().serverErrorMessage?.constraint
        return jdbc.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name")
            .param("name", name.shouldNotBeNull())
            .query(String::class.java)
            .single()
    }

    private fun insert(row: Row) {
        jdbc.sql("INSERT INTO declaration (${row.keys.joinToString()}) VALUES (${row.values.joinToString()})").update()
    }
}
