package dev.docket.service.store

import dev.docket.domain.declaration.Filing
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

/** The table `send_order`: what the office must still get. */
@Repository
class SendOrderRows(private val jdbc: JdbcClient) {
    /** Due at once. The body is stored here and never made again, so every try sends the same one. */
    fun insert(filing: Filing, at: Instant): Unit = TODO("$jdbc $filing $at")
}
