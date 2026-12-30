package dev.docket.service.office

import dev.docket.domain.declaration.Lrn
import dev.docket.domain.filing.Notice
import kotlinx.serialization.json.JsonObject

private val NOTICE_ID = Regex("[!-~]{1,40}")

/** Given by the office. A copy of a notice has the same one. */
@JvmInline
value class NoticeId(val text: String) {
    init {
        require(NOTICE_ID.matches(text)) { "a notice id has 1 to 40 visible characters" }
    }
}

/** A notice as it came. The [lrn] can be unknown, and the [body] can make no sense: both are settled when it is applied. */
data class NewNotice(val seq: Long, val id: NoticeId, val lrn: String, val body: JsonObject)

/** Null when it is no list of notices after [after]. */
internal fun readPage(text: String, after: Long): List<NewNotice>? = TODO("$text $after")

/** Null when a value is missing or wrong. [body] is the one of a [NewNotice], and [lrn] is the declaration it is about. */
internal fun readNotice(body: JsonObject, lrn: Lrn): Notice? = TODO("$body $lrn")
