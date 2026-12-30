package dev.docket.domain.duty

import dev.docket.domain.money.MAX_PENCE
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin

private const val MAX_LINES = 99
private const val MAX_TEXT = 300
private const val MAX_NAME = 64

public const val OFFICE_NAME: String = "office"

/** One rule for the name of a person and for the reference of an invoice. [what] says in the error which one it is. */
public fun requireName(text: String, what: String) {
    require(text.isNotBlank() && text.length <= MAX_NAME) { "$what needs 1 to $MAX_NAME characters, not only blanks" }
    require(text.canBeStored()) { "$what has a character that cannot be stored" }
}

/** The history calls the customs office by [OFFICE_NAME], so a person cannot have this name. */
public fun requirePersonName(text: String) {
    requireName(text, "the name of the person")
    require(!text.trim().equals(OFFICE_NAME, ignoreCase = true)) { "'$OFFICE_NAME' is not the name of a person" }
}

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
        requireName(reference, "the reference of the invoice")
        require(lines.size in 1..MAX_LINES) { "an invoice has 1 to $MAX_LINES lines, not ${lines.size}" }
        require(lines.map { it.number } == (1..lines.size).toList()) { "the lines are not numbered from 1 in order" }
        require(lines.sumOf { it.value.value } <= MAX_PENCE) { "all lines together are more than $MAX_PENCE pence" }
    }
}

/** What a person has decided for one line. */
public data class Approval(val code: CommodityCode, val documents: Set<DocumentCode>, val approvedBy: String) {
    init {
        requirePersonName(approvedBy)
    }
}
