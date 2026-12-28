package dev.docket.domain.duty

import dev.docket.domain.money.MAX_PENCE
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin

private const val MAX_LINES = 99
private const val MAX_TEXT = 300
private const val MAX_NAME = 64

/** PostgreSQL cannot keep U+0000, and half of a surrogate pair would come back as another character. */
public fun String.canBeStored(): Boolean = '\u0000' !in this && Charsets.UTF_8.newEncoder().canEncode(this)

public data class InvoiceLine(val number: Int, val description: String, val value: Pence, val origin: Origin) {
    init {
        require(description.length in 1..MAX_TEXT) { "line $number needs a text of 1 to $MAX_TEXT characters" }
        require(description.canBeStored()) { "the text of line $number has a character that cannot be stored" }
        require(value.value > 0) { "line $number has no value" }
    }
}

/** The lines are numbered from 1, in order. */
public data class Invoice(
    val reference: String,
    val lines: List<InvoiceLine>,
    val transportToBorder: Pence,
    val costsAfterBorder: Pence,
) {
    init {
        require(reference.canBeStored()) { "the reference has a character that cannot be stored" }
        require(lines.size in 1..MAX_LINES) { "an invoice has 1 to $MAX_LINES lines, not ${lines.size}" }
        require(lines.map { it.number } == (1..lines.size).toList()) { "the lines are not numbered from 1 in order" }
        require(lines.sumOf { it.value.value } <= MAX_PENCE) { "all lines together are more than $MAX_PENCE pence" }
    }
}

/** What a person has decided for one line. */
public data class Approval(val code: CommodityCode, val documents: Set<DocumentCode>, val approvedBy: String) {
    init {
        require(approvedBy.isNotBlank() && approvedBy.length <= MAX_NAME && approvedBy.canBeStored()) {
            "an approval needs the name of a person with 1 to $MAX_NAME characters"
        }
    }
}
