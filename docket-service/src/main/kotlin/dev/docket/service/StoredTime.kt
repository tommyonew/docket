package dev.docket.service

import java.time.Instant
import java.time.temporal.ChronoUnit

/** PostgreSQL keeps microseconds. A time with more would come back as another one. */
internal fun Instant.asStored(): Instant = truncatedTo(ChronoUnit.MICROS)
