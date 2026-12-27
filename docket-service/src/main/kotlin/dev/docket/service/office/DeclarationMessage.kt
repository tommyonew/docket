package dev.docket.service.office

import dev.docket.domain.declaration.Filing
import kotlinx.serialization.Serializable

/** What the office gets for one declaration. The names are those of the office. */
@Serializable
internal data class DeclarationMessage(
    val lrn: String,
    val reference: String,
    val dutyPence: Long,
    val vatPence: Long,
    val lines: List<LineMessage>,
)

@Serializable
internal data class LineMessage(
    val line: Int,
    val code: String,
    val origin: String,
    val documents: List<String>,
    val customsValuePence: Long,
    val dutyPence: Long,
    val vatPence: Long,
)

internal fun Filing.toMessage(): DeclarationMessage = TODO()
