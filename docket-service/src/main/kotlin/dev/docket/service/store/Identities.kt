package dev.docket.service.store

import dev.docket.domain.duty.canBeStored

private const val MAX_NAME = 64
private val REQUEST_ID = Regex("[A-Za-z0-9_-]{1,64}")

/** The caller makes it, so that the same request can be sent again without a second declaration. */
@JvmInline
value class RequestId(val text: String) {
    init {
        require(REQUEST_ID.matches(text)) { "a request id has 1 to 64 characters from A-Z, a-z, 0-9, - and _" }
    }
}

/** Who made a change, for the history: a person, or the office. */
@JvmInline
value class Actor(val name: String) {
    init {
        require(name.isNotBlank() && name.length <= MAX_NAME && name.canBeStored()) {
            "the history needs a name of 1 to $MAX_NAME characters"
        }
    }
}
