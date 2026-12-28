package dev.docket.service.grpc

import dev.docket.api.v1.ExplainReply
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.duty.Reason
import dev.docket.api.v1.Reason as ReasonMessage

internal fun Declaration.toExplanation(): ExplainReply = TODO()

internal fun Reason.toMessage(): ReasonMessage = TODO()
