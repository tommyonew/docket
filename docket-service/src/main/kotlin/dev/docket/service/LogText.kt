package dev.docket.service

import org.springframework.core.NestedRuntimeException
import java.sql.SQLException

private const val MAX_CAUSES = 5
private val LINE_BREAK = Regex("\\s*\\R\\s*")

/**
 * One line. The error of a database can quote the row that it refused, so of those only the name goes into the log. The
 * text of other errors can have line breaks, for example when a tariff file is no JSON.
 */
internal fun describe(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString(", caused by ") {
        if (it is NestedRuntimeException || it is SQLException) it.javaClass.name else it.toString()
    }
    val place = error.stackTrace.firstOrNull { it.className.startsWith("dev.docket.") }
    val all = if (place == null) causes else "$causes, at $place"
    return all.replace(LINE_BREAK, " ")
}
