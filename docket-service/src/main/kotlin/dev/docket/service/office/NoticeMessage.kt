package dev.docket.service.office

import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.duty.storable
import dev.docket.domain.filing.Notice
import dev.docket.service.asStored
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.DateTimeException
import java.time.Instant

private val NOTICE_ID = Regex("[!-~]{1,40}")
private const val LRN_COLUMN = 22

/** PostgreSQL has no year 300000, and it turns a time long before our own into another one. */
private val POSSIBLE_TIMES = Instant.parse("2000-01-01T00:00:00Z")..Instant.parse("9999-12-31T00:00:00Z")

private val READER = Json { ignoreUnknownKeys = true }

/** Given by the office. A copy of a notice has the same one. */
@JvmInline
value class NoticeId(val text: String) {
    init {
        require(NOTICE_ID.matches(text)) { "a notice id has 1 to 40 visible characters" }
    }
}

/** A notice as it came. The [lrn] can be unknown, and the [body] can make no sense: both are settled when it is applied. */
data class NewNotice(val seq: Long, val id: NoticeId, val lrn: String, val body: JsonObject)

/** The words of the office. A field that only the office knows is left out. */
@Serializable
private data class NoticeMessage(
    val lrn: String,
    val kind: Kind,
    val mrn: String?,
    val at: String,
    val problems: List<String>,
) {
    enum class Kind { ACCEPTED, REFUSED, RELEASED }
}

/** Null when it is no list of notices after [after]. One that makes no sense is still in it. */
internal fun readPage(text: String, after: Long): List<NewNotice>? = orNull {
    val page = Json.parseToJsonElement(text).jsonArray.map { it.jsonObject.toNewNotice() }
    page.takeIf { notices -> notices.all { it.seq > after } }
}

/** Null when a value is missing or wrong. [body] is the one of a [NewNotice], and [lrn] is the declaration it is about. */
internal fun readNotice(body: JsonObject, lrn: Lrn): Notice? = orNull {
    val message = READER.decodeFromJsonElement<NoticeMessage>(body)
    val at = Instant.parse(message.at).asStored()
    require(at in POSSIBLE_TIMES) { "nothing was filed at such a time" }
    when (message.kind) {
        NoticeMessage.Kind.ACCEPTED -> Notice.AcceptedNotice(lrn, at, Mrn(message.mrn.orEmpty()))
        NoticeMessage.Kind.REFUSED -> Notice.RefusedNotice(lrn, at, message.problems)
        NoticeMessage.Kind.RELEASED -> Notice.ReleasedNotice(lrn, at, Mrn(message.mrn.orEmpty()))
    }
}

private fun JsonObject.toNewNotice(): NewNotice {
    val lrn = textOf("lrn").take(LRN_COLUMN).storable()
    return NewNotice(textOf("seq").toLong(), NoticeId(textOf("noticeId")), lrn, storedBody())
}

private fun JsonObject.textOf(name: String): String = (get(name) as? JsonPrimitive)?.contentOrNull.orEmpty()

/** Something that the database could refuse would stop every notice after it, so nothing is stored as it came. */
private fun JsonObject.storedBody(): JsonObject {
    val message = orNull { READER.decodeFromJsonElement<NoticeMessage>(this) }
        ?: return JsonObject(mapOf("unreadable" to JsonPrimitive(toString().storable())))
    val storable = message.copy(
        lrn = message.lrn.storable(),
        mrn = message.mrn?.storable(),
        at = message.at.storable(),
        problems = message.problems.map { it.storable() },
    )
    return Json.encodeToJsonElement(storable).jsonObject
}

/**
 * The two exceptions of a text that is no JSON, no number, no time or no value of its type. The third one comes from
 * the JSON library, which calls itself for each value inside another one, and the office decides how many there are.
 */
private inline fun <T> orNull(read: () -> T): T? = try {
    read()
} catch (_: IllegalArgumentException) {
    null
} catch (_: DateTimeException) {
    null
} catch (_: StackOverflowError) {
    null
}
