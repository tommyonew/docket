package dev.docket.service.store

import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.service.office.NoticeId
import org.springframework.stereotype.Component
import java.time.Instant

/** A send order that a person has now. */
data class OrderForPerson(val lrn: Lrn, val firstSentAt: Instant?, val problem: String)

/** [lrn] is the text of the office, cut to the length of the column. */
data class NoticeConflict(val id: NoticeId, val lrn: String, val why: String, val receivedAt: Instant)

data class ForPerson(
    val unclear: List<NeedsBroker>,
    val orders: List<OrderForPerson>,
    val conflicts: List<NoticeConflict>,
)

/** What the service cannot settle alone. Each list has the oldest first. */
@Component
class PersonStore(
    private val declarations: DeclarationRows,
    private val sendOrders: SendOrderRows,
    private val notices: NoticeRows,
) {
    /** The orders before the conflicts: a notice that comes in between can show up twice, but it never hides anything. */
    fun list(): ForPerson = ForPerson(declarations.unclear(), sendOrders.forPerson(), notices.conflicts())
}
