package dev.docket.service.explain

import dev.docket.domain.tariff.Tariff

/** What `make explain` answers. */
internal sealed interface Answer {
    data class Explained(val text: String) : Answer

    data class NotUnderstood(val why: String) : Answer
}

/** Explains the duty on one line of goods. [typed] has the code, the origin, the value, the docs and the day (on). */
internal fun answer(typed: Map<String, String>, tariff: Tariff): Answer = TODO("explain $typed with $tariff")
