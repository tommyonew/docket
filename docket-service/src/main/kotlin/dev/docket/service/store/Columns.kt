package dev.docket.service.store

import kotlinx.serialization.json.Json
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.sql.ResultSet
import java.sql.Types
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** PostgreSQL keeps microseconds. A time with more would come back as another one. */
internal fun Clock.now(): Instant = instant().truncatedTo(ChronoUnit.MICROS)

/**
 * Without a transaction, an error after the first statement would leave a declaration without its history, and the lock
 * on a send order would end with the statement that took it.
 */
internal fun checkTransaction() = check(TransactionSynchronizationManager.isActualTransactionActive()) {
    "this is done only inside a transaction"
}

internal inline fun <reified T : Any> StatementSpec.json(name: String, value: T?): StatementSpec =
    param(name, value?.let { Json.encodeToString(it) }, Types.OTHER)

internal fun StatementSpec.time(name: String, value: Instant?): StatementSpec =
    param(name, value?.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)

/*
 * Trap T4: a column can be null although the Java type does not show it. So each of these says what it expects.
 */

internal fun ResultSet.text(column: String): String = textOrNull(column) ?: error("$column is empty")

internal fun ResultSet.textOrNull(column: String): String? = getString(column)

internal inline fun <reified T : Any> ResultSet.json(column: String): T = Json.decodeFromString(text(column))

internal inline fun <reified T : Any> ResultSet.jsonOrNull(column: String): T? =
    textOrNull(column)?.let { Json.decodeFromString(it) }

internal fun ResultSet.timeOrNull(column: String): Instant? {
    val time: OffsetDateTime? = getObject(column, OffsetDateTime::class.java)
    return time?.toInstant()
}
