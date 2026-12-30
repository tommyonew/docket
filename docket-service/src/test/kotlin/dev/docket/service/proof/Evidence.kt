package dev.docket.service.proof

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.money.Pence
import dev.docket.office.Incident
import dev.docket.service.store.Change
import dev.docket.service.store.Stored
import dev.docket.office.Filing as Booked

/** A send order, with its body read by the office and not by the service. */
internal data class OrderEvidence(val lrn: String, val body: Booked, val status: String)

internal data class NoticeEvidence(val id: String, val status: String)

/** What the caller sent, and what it heard. [filedTotal] is null when nobody filed the declaration. */
internal data class Told(
    val id: DeclarationId,
    val invoice: Invoice,
    val approvals: Map<Int, Approval>,
    val filedTotal: Pence?,
)

/** What the office tells whoever started it, and no client. */
internal data class Seen(val lrn: String, val incident: Incident)

/** Everything that a round leaves behind: with the caller, in the tables of the service and in the office. */
internal data class Evidence(
    val told: List<Told>,
    val declarations: List<Stored>,
    val orders: List<OrderEvidence>,
    val books: List<Booked>,
    val history: Map<DeclarationId, List<Change>>,
    val notices: List<NoticeEvidence>,
    val seen: List<Seen>,
)

/** The checks of SPEC.md 7.1. */
internal enum class Check { A1, A2, A3, A4, A5, A6, A7, A8 }

internal data class Finding(val check: Check, val text: String) {
    override fun toString() = "$check: $text"
}
