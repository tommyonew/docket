package dev.docket.service.office

/** The JSON of a declaration as it was read from the database. It goes to the office like this and is never made again. */
@JvmInline
value class StoredMessage(val json: String)
