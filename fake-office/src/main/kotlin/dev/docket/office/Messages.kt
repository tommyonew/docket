package dev.docket.office

import kotlinx.serialization.Serializable

/** What a client sends. Written for the office alone, so that it shares no error with the service. */
@Serializable
data class Filing(
    val lrn: String,
    val reference: String,
    val dutyPence: Long,
    val vatPence: Long,
    val lines: List<FilingLine>,
)

@Serializable
data class FilingLine(
    val line: Int,
    val code: String,
    val origin: String,
    val documents: List<String>,
    val customsValuePence: Long,
    val dutyPence: Long,
    val vatPence: Long,
)

/** One entry of the books. */
@Serializable
data class Entry(val receivedAt: String, val declaration: Filing)

enum class NoticeKind { ACCEPTED, REFUSED, RELEASED }

/** [at] is when it happened. [seq] says in which order the notices went out, and that can be another one. */
@Serializable
data class Notice(
    val seq: Long,
    val noticeId: String,
    val lrn: String,
    val kind: NoticeKind,
    val mrn: String?,
    val at: String,
    val problems: List<String>,
)
