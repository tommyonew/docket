package dev.docket.service.store

import dev.docket.service.office.NewNotice
import dev.docket.service.office.NoticeId
import kotlinx.serialization.json.JsonObject
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant
import kotlin.jvm.optionals.getOrNull

private const val SELECT_CURSOR = "SELECT last_seq FROM notice_cursor WHERE id = 1"

private const val INSERT = """
INSERT INTO notice (notice_id, seq, lrn, body, status, received_at)
VALUES (:noticeId, :seq, :lrn, :body, 'WAITING', :receivedAt)
ON CONFLICT (notice_id) DO NOTHING
"""

private const val MOVE_CURSOR = "UPDATE notice_cursor SET last_seq = GREATEST(last_seq, :seq) WHERE id = 1"

private const val SELECT_WAITING = "SELECT lrn, notice_id FROM notice WHERE status = 'WAITING' ORDER BY seq"

private const val LOCK = "SELECT lrn, body, status FROM notice WHERE notice_id = :noticeId FOR UPDATE"

private const val FINISH = "UPDATE notice SET status = :status, why = :why WHERE notice_id = :noticeId"

private const val SELECT_CONFLICTS = """
SELECT notice_id, lrn, why, received_at FROM notice WHERE status = 'CONFLICT' ORDER BY received_at, seq
"""

/** The status names of 4.1. */
internal enum class NoticeStatus { WAITING, APPLIED, REPEATED, CONFLICT }

internal class WaitingNotice(val lrn: String, val id: NoticeId)

internal class StoredNotice(val lrn: String, val body: JsonObject, val status: NoticeStatus)

/** The tables `notice` and `notice_cursor`. */
@Repository
class NoticeRows(private val jdbc: JdbcClient) {
    internal fun cursor(): Long = jdbc.sql(SELECT_CURSOR).query(Long::class.java).single()

    /** Does nothing for an id that is known. */
    internal fun insert(notice: NewNotice, at: Instant) {
        jdbc.sql(INSERT)
            .param("noticeId", notice.id.text)
            .param("seq", notice.seq)
            .param("lrn", notice.lrn)
            .json("body", notice.body)
            .time("receivedAt", at)
            .update()
    }

    internal fun moveCursor(seq: Long) {
        checkTransaction()
        jdbc.sql(MOVE_CURSOR).param("seq", seq).update()
    }

    /** In the order in which they came. */
    internal fun waiting(): List<WaitingNotice> = jdbc.sql(SELECT_WAITING).query { row, _ ->
        WaitingNotice(row.text("lrn"), NoticeId(row.text("notice_id")))
    }.list()

    internal fun conflicts(): List<NoticeConflict> = jdbc.sql(SELECT_CONFLICTS).query { row, _ ->
        val receivedAt = checkNotNull(row.timeOrNull("received_at")) { "received_at is empty" }
        NoticeConflict(NoticeId(row.text("notice_id")), row.text("lrn"), row.text("why"), receivedAt)
    }.list()

    /** Another reader that wants the same one waits until the transaction ends. */
    internal fun lock(id: NoticeId): StoredNotice {
        checkTransaction()
        val found = jdbc.sql(LOCK).param("noticeId", id.text).query { row, _ ->
            StoredNotice(row.text("lrn"), row.json("body"), NoticeStatus.valueOf(row.text("status")))
        }.optional().getOrNull()
        return checkNotNull(found) { "notice ${id.text} is not stored" }
    }

    internal fun finish(id: NoticeId, status: NoticeStatus, why: String?) {
        checkTransaction()
        jdbc.sql(FINISH).param("noticeId", id.text).param("status", status.name).param("why", why).update()
    }
}
