package dev.docket.service.store

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec
import java.sql.ResultSet
import java.sql.Types
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** PostgreSQL keeps microseconds. A time with more would come back as another one. */
internal fun Clock.now(): Instant = instant().truncatedTo(ChronoUnit.MICROS)

internal inline fun <reified T : Any> StatementSpec.json(name: String, value: T?): StatementSpec =
    param(name, value?.let { Json.encodeToString(it) }, Types.OTHER)

internal fun StatementSpec.time(name: String, value: Instant?): StatementSpec =
    param(name, value?.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)

/*
 * Trap T4: a column can be null although the Java type does not show it. So each of these says what it expects.
 */

internal fun ResultSet.text(column: String): String = textOrNull(column) ?: error("$column is empty")

internal fun ResultSet.textOrNull(column: String): String? = getString(column)

internal inline fun <reified T : Any> ResultSet.json(column: String): T = readJson(column, text(column))

internal inline fun <reified T : Any> ResultSet.jsonOrNull(column: String): T? =
    textOrNull(column)?.let { readJson(column, it) }

/** The library quotes the row in its message, but no product text and no name may get into the log. */
internal inline fun <reified T : Any> readJson(column: String, text: String): T = try {
    Json.decodeFromString(text)
} catch (_: SerializationException) {
    throw IllegalArgumentException("$column has JSON that does not fit")
}

internal fun ResultSet.timeOrNull(column: String): Instant? {
    val time: OffsetDateTime? = getObject(column, OffsetDateTime::class.java)
    return time?.toInstant()
}
