package dev.docket.service.grpc

import dev.docket.api.v1.ListForPersonReply
import dev.docket.api.v1.ListForPersonReplyKt.noticeConflict
import dev.docket.api.v1.ListForPersonReplyKt.orderForPerson
import dev.docket.api.v1.ListForPersonReplyKt.unclearDeclaration
import dev.docket.api.v1.listForPersonReply
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.service.store.ForPerson
import dev.docket.service.store.NoticeConflict
import dev.docket.service.store.OrderForPerson
import dev.docket.api.v1.ListForPersonReply.NoticeConflict as ConflictMessage
import dev.docket.api.v1.ListForPersonReply.OrderForPerson as OrderMessage

internal fun ForPerson.toReply(): ListForPersonReply {
    val from = this
    return listForPersonReply {
        unclearDeclarations += from.unclear.map { it.toUnclearDeclaration() }
        orders += from.orders.map { it.toMessage() }
        conflicts += from.conflicts.map { it.toMessage() }
    }
}

private fun NeedsBroker.toUnclearDeclaration(): ListForPersonReply.UnclearDeclaration {
    val from = this
    return unclearDeclaration {
        declarationId = from.id.value
        reference = from.invoice.reference
        reasons += from.reasons.map { it.toMessage() }
    }
}

private fun OrderForPerson.toMessage(): OrderMessage {
    val from = this
    return orderForPerson {
        declarationId = from.lrn.declaration.value
        lrn = from.lrn.text
        from.firstSentAt?.let { firstSentAt = it.toMessage() }
        problem = from.problem
    }
}

private fun NoticeConflict.toMessage(): ConflictMessage {
    val from = this
    return noticeConflict {
        noticeId = from.id.text
        lrn = from.lrn
        why = from.why
        receivedAt = from.receivedAt.toMessage()
    }
}
