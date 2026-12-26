package dev.docket.domain.duty

import dev.docket.domain.tariff.Tariff
import java.time.LocalDate

/** Rules D1 to D12. */
public fun assess(invoice: Invoice, approvals: Map<Int, Approval>, tariff: Tariff, on: LocalDate): Assessed = TODO()
