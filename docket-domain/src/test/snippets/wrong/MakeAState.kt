package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import java.time.Instant

class MakeAState(val id: DeclarationId, val invoice: Invoice, val codes: Map<Int, Approval>, val sums: Assessment) {
    fun draft() = Draft(id, invoice, codes)

    fun needsBroker() = NeedsBroker(id, invoice, codes, emptyList())

    fun ready() = Ready(id, invoice, codes, sums)

    fun filing(at: Instant) = Filing(id, invoice, codes, sums, at)

    fun accepted(at: Instant, mrn: Mrn) = Accepted(id, invoice, codes, sums, at, mrn, at)

    fun released(at: Instant, mrn: Mrn) = Released(id, invoice, codes, sums, at, mrn, at, at)

    fun refused(at: Instant) = Refused(id, invoice, codes, sums, at, emptyList())
}
