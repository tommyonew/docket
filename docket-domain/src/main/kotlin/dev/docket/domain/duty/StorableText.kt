package dev.docket.domain.duty

/** PostgreSQL cannot keep U+0000, and half of a surrogate pair would come back as another character. */
internal fun String.canBeStored(): Boolean = '\u0000' !in this && Charsets.UTF_8.newEncoder().canEncode(this)

/** For a text that nobody can send back to its author: each character that cannot be stored becomes U+FFFD. */
public fun String.storable(): String = TODO(this)
