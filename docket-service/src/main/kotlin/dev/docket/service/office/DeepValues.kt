package dev.docket.service.office

/** A page needs 3: the list, the notice and its problems. */
private const val DEEPEST = 20

/**
 * This JSON without what lies more than [DEEPEST] values deep. The office decides how deep that is, and the JSON library
 * calls itself for each value inside another one, so a single notice could use up the stack.
 */
internal fun String.withoutDeepValues(): String = buildString {
    // The place of the scan: how many values are open, and whether it is inside a text.
    var depth = 0
    var isInText = false
    var isEscaped = false
    for (char in this@withoutDeepValues) {
        if (!isInText && (char == ']' || char == '}')) depth--
        if (depth <= DEEPEST) append(char)
        if (!isInText && (char == '[' || char == '{')) depth++
        if (char == '"' && !isEscaped) isInText = !isInText
        isEscaped = isInText && !isEscaped && char == '\\'
    }
}
