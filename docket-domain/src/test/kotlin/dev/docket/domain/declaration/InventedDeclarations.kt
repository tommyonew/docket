package dev.docket.domain.declaration

import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.CODE_A
import dev.docket.domain.duty.CODE_B
import dev.docket.domain.duty.DAY
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.Y053
import dev.docket.domain.duty.approval
import dev.docket.domain.duty.assess
import dev.docket.domain.duty.baseDuty
import dev.docket.domain.duty.control
import dev.docket.domain.duty.entry
import dev.docket.domain.duty.exampleB
import dev.docket.domain.duty.info
import dev.docket.domain.duty.invoice
import dev.docket.domain.duty.line
import dev.docket.domain.duty.tariff
import dev.docket.domain.duty.vat
import dev.docket.domain.money.Rate
import dev.docket.domain.tariff.DutyAmount
import dev.docket.domain.tariff.Measure
import io.kotest.matchers.types.shouldBeInstanceOf
import java.time.Instant

/**
 * Two lines of 1,000 pounds each, so each carries half of the transport and of the costs, which are not equal. Code A
 * has 6% duty, needs Y053 and has a relief, code B has 12% duty, and the VAT is 20%.
 */
internal val ID = DeclarationId(123)
internal val INVOICE = invoice(line(1, 100_000), line(2, 100_000), transport = 10_000, costs = 30_000)
private val RELIEF = Measure.Relief(info("117", "Suspension for ships"), DutyAmount.Percent(Rate(0)))
internal val TARIFF = tariff(
    entry(CODE_A, baseDuty(60_000), vat(200_000), control(setOf(Y053)), RELIEF),
    exampleB,
)
internal val APPROVAL_A = approval(CODE_A, setOf(Y053))
internal val APPROVAL_B = approval(CODE_B)
internal val APPROVALS = mapOf(1 to APPROVAL_A, 2 to APPROVAL_B)
internal val ASSESSMENT = assess(INVOICE, APPROVALS, TARIFF, DAY).shouldBeInstanceOf<Assessed.Done>().assessment
internal val REASONS = listOf(Reason.DocumentMissing(1, "measure 724", setOf(Y053)))

internal val FILED_AT: Instant = Instant.parse("2026-12-27T10:00:00Z")
internal val ACCEPTED_AT: Instant = Instant.parse("2026-12-28T03:00:00Z")
internal val RELEASED_AT: Instant = Instant.parse("2026-12-29T04:30:00Z")
internal val MRN = Mrn("26GB00000000000009")
internal val PROBLEMS = listOf("The importer is not known.", "Line 2 has no weight.")

/** One of each state, made without a move. */
internal val draft = Draft(ID, INVOICE, mapOf(2 to APPROVAL_B))
internal val needsBroker = NeedsBroker(ID, INVOICE, mapOf(1 to approval(CODE_A), 2 to APPROVAL_B), REASONS)
internal val ready = Ready(ID, INVOICE, APPROVALS, ASSESSMENT)
internal val filing = Filing(ID, INVOICE, APPROVALS, ASSESSMENT, FILED_AT)
internal val accepted = Accepted(ID, INVOICE, APPROVALS, ASSESSMENT, FILED_AT, MRN, ACCEPTED_AT)
internal val released = Released(ID, INVOICE, APPROVALS, ASSESSMENT, FILED_AT, MRN, ACCEPTED_AT, RELEASED_AT)
internal val refused = Refused(ID, INVOICE, APPROVALS, ASSESSMENT, FILED_AT, PROBLEMS)
