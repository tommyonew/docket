package dev.docket.service.proof

import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.Change
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.text
import dev.docket.service.store.timeOrNull
import kotlinx.serialization.json.Json
import org.springframework.jdbc.core.simple.JdbcClient

/** Reads everything that a round has left, after its end. */
internal class EvidenceReader(private val jdbc: JdbcClient, private val office: WatchedOffice) {
    fun read(told: List<Told>) = Evidence(
        told = told,
        declarations = ids().map { checkNotNull(DeclarationRows(jdbc).find(it)) },
        orders = jdbc.sql("SELECT lrn, body, status FROM send_order ORDER BY lrn").query { row, _ ->
            OrderEvidence(row.text("lrn"), Json.decodeFromString(row.text("body")), row.text("status"))
        }.list(),
        books = office.books().map { it.declaration },
        history = jdbc.sql("SELECT * FROM history ORDER BY declaration_id, version").query { row, _ ->
            val change = Change(row.getInt("version"), row.text("state"), row.text("actor"), row.timeOrNull("at"))
            DeclarationId(row.getLong("declaration_id")) to change
        }.list().groupBy({ it.first }, { it.second }),
        notices = jdbc.sql("SELECT notice_id, status FROM notice ORDER BY seq").query { row, _ ->
            NoticeEvidence(row.text("notice_id"), row.text("status"))
        }.list(),
        seen = office.seen,
    )

    private fun ids(): List<DeclarationId> =
        jdbc.sql("SELECT id FROM declaration ORDER BY id").query { row, _ -> DeclarationId(row.getLong("id")) }.list()
}
