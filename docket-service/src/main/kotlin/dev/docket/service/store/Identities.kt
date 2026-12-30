package dev.docket.service.store

import dev.docket.domain.duty.OFFICE_NAME
import dev.docket.domain.duty.requireName

private val REQUEST_ID = Regex("[A-Za-z0-9_-]{1,64}")

/** The caller makes it, so that the same request can be sent again without a second declaration. */
@JvmInline
value class RequestId(val text: String) {
    init {
        require(REQUEST_ID.matches(text)) { "a request id has 1 to 64 characters from A-Z, a-z, 0-9, - and _" }
    }
}

/** Who made a change, for the history. */
sealed interface Actor {
    val name: String
}

@JvmInline
value class Person(override val name: String) : Actor {
    init {
        requireName(name, "the name of the person")
    }
}

/** The customs office. Its notices make a change, and no person does. */
data object Office : Actor {
    override val name = OFFICE_NAME
}
