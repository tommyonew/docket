package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice

/** The first two have no amount yet, so there the invoice is changed. */
class ChangeWithCopy(val cheaper: Assessment, val smaller: Invoice) {
    fun change(draft: Draft) = draft.copy(invoice = smaller)

    fun change(unclear: NeedsBroker) = unclear.copy(invoice = smaller)

    fun change(ready: Ready) = ready.copy(assessment = cheaper)

    fun change(filing: Filing) = filing.copy(assessment = cheaper)

    fun change(accepted: Accepted) = accepted.copy(assessment = cheaper)

    fun change(released: Released) = released.copy(assessment = cheaper)

    fun change(refused: Refused) = refused.copy(assessment = cheaper)
}
