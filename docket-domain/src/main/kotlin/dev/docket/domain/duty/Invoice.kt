package dev.docket.domain.duty

import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin

public data class InvoiceLine(val number: Int, val description: String, val value: Pence, val origin: Origin)

/** The lines are numbered from 1, in order. */
public data class Invoice(
    val reference: String,
    val lines: List<InvoiceLine>,
    val transportToBorder: Pence,
    val costsAfterBorder: Pence,
)

/** What a person has decided for one line. */
public data class Approval(val code: CommodityCode, val documents: Set<DocumentCode>, val approvedBy: String)
