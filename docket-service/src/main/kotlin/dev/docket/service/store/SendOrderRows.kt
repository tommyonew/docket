package dev.docket.service.store

import dev.docket.domain.declaration.Filing
import dev.docket.service.office.toMessage
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

private const val INSERT = """
INSERT INTO send_order (lrn, body, status, attempts, next_try_at)
VALUES (:lrn, :body, 'WAITING', 0, :nextTryAt)
"""

/** The table `send_order`: what the office must still get. */
@Repository
class SendOrderRows(private val jdbc: JdbcClient) {
    /** Due at once. The body is stored here and never made again, so every try sends the same one. */
    fun insert(filing: Filing, at: Instant) {
        jdbc.sql(INSERT)
            .param("lrn", filing.lrn.text)
            .json("body", filing.toMessage())
            .time("nextTryAt", at)
            .update()
    }
}
