package dev.docket.service.store

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException

private const val AT = "'2026-12-27T10:00:00Z'"

/** The tables that later slices fill. Their rules are in the first migration already. */
class OtherTablesIT : DatabaseIT() {
    @BeforeEach
    fun storeAFiledDeclaration() = run(
        """
        INSERT INTO declaration (id, request_id, state, version, invoice, approvals, assessment, lrn, filed_at)
        VALUES (1, 'r-1', 'FILING', 4, '{}', '{}', '{}', 'DK000000000001', $AT)
        """,
    )

    @Test
    fun `each version of a declaration has one history row`() {
        val row = "INSERT INTO history VALUES (1, 4, 'FILING', 'Alex Example', $AT)"
        shouldNotThrowAny { run(row) }
        refuses(row)
        refuses("INSERT INTO history VALUES (2, 1, 'DRAFT', 'Alex Example', $AT)")
        count("history") shouldBe 1
    }

    @Test
    fun `a filed declaration has one send order, with a known status`() {
        refuses(sendOrder(lrn = "DK000000000002"))
        refuses(sendOrder(status = "LOST"))
        refuses(sendOrder(attempts = -1))
        count("send_order") shouldBe 0
        shouldNotThrowAny { run(sendOrder()) }
        refuses(sendOrder())
        count("send_order") shouldBe 1
    }

    @Test
    fun `a notice is stored once, with a known status`() {
        refuses(notice(status = "LOST"))
        count("notice") shouldBe 0
        shouldNotThrowAny { run(notice()) }
        refuses(notice(seq = 2))
        count("notice") shouldBe 1
    }

    @Test
    fun `there is one cursor, and it starts at 0`() {
        // In tables that no other test has touched.
        Flyway.configure().dataSource(Database.dataSource).schemas("untouched").load().migrate()
        jdbc.sql("SELECT last_seq FROM untouched.notice_cursor").query(Long::class.java).single() shouldBe 0
        jdbc.sql("DROP SCHEMA untouched CASCADE").update()
        refuses("INSERT INTO notice_cursor VALUES (2, 0)")
        refuses("INSERT INTO notice_cursor VALUES (1, 0)")
        refuses("UPDATE notice_cursor SET last_seq = -1")
        count("notice_cursor") shouldBe 1
    }

    private fun sendOrder(lrn: String = "DK000000000001", status: String = "WAITING", attempts: Int = 0) =
        "INSERT INTO send_order (lrn, body, status, attempts, next_try_at) " +
            "VALUES ('$lrn', '{}', '$status', $attempts, $AT)"

    private fun notice(seq: Int = 1, status: String = "WAITING") =
        "INSERT INTO notice VALUES ('n-1', $seq, 'DK000000000001', '{}', '$status', NULL, $AT)"

    private fun refuses(sql: String) {
        shouldThrow<DataIntegrityViolationException> { run(sql) }
    }

    private fun run(sql: String) {
        jdbc.sql(sql).update()
    }
}
