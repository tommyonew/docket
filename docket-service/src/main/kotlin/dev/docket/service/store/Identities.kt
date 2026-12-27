package dev.docket.service.store

/** The caller makes it, so that the same request can be sent again without a second declaration. */
@JvmInline
value class RequestId(val text: String)

/** Who made a change, for the history: a person, or the office. */
@JvmInline
value class Actor(val name: String)
