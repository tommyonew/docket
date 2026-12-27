package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.duty.Approval
import dev.docket.domain.tariff.Tariff
import java.time.LocalDate

class ApproveAfterFiling(val approval: Approval, val tariff: Tariff, val on: LocalDate) {
    fun approve(filing: Filing) = filing.approve(1, approval, tariff, on)

    fun approve(accepted: Accepted) = accepted.approve(1, approval, tariff, on)

    fun approve(released: Released) = released.approve(1, approval, tariff, on)

    fun approve(refused: Refused) = refused.approve(1, approval, tariff, on)
}
