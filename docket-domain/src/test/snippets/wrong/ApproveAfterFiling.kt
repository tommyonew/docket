package snippets

import dev.docket.domain.declaration.Filing
import dev.docket.domain.duty.Approval
import dev.docket.domain.tariff.Tariff
import java.time.LocalDate

fun approveAfterFiling(filing: Filing, approval: Approval, tariff: Tariff, on: LocalDate) =
    filing.approve(1, approval, tariff, on)
