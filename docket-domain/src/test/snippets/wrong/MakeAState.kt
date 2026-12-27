package snippets

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Ready
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice

fun makeAState(id: DeclarationId, invoice: Invoice, approvals: Map<Int, Approval>, assessment: Assessment) =
    Ready(id, invoice, approvals, assessment)
