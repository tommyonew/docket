package dev.docket.service.proof

import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.Change
import dev.docket.service.store.Stored
import dev.docket.office.Filing as Booked

/** A send order, with its body read by the office and not by the service. */
internal data class OrderEvidence(val lrn: String, val body: Booked, val status: String)

internal data class NoticeEvidence(val id: String, val status: String)

/** Everything that a round leaves behind: the tables of the service and the books of the office. */
internal data class Evidence(
    val declarations: List<Stored>,
    val orders: List<OrderEvidence>,
    val books: List<Booked>,
    val history: Map<DeclarationId, List<Change>>,
    val notices: List<NoticeEvidence>,
)

/** The checks of SPEC.md 7.1. */
internal enum class Check { A1, A2, A3, A4, A5, A6 }

internal data class Finding(val check: Check, val text: String) {
    override fun toString() = "$check: $text"
}
