package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Sent
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.declaration.toSnapshot
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val log = LoggerFactory.getLogger(DeclarationStore::class.java)

/** What a caller can do with a declaration. Each change is one transaction, and the answer comes after its commit. */
@Component
class DeclarationStore(
    private val declarations: DeclarationRows,
    private val sendOrders: SendOrderRows,
    private val transactions: TransactionOperations,
    private val tariff: Tariff,
    private val clock: Clock,
) {
    fun find(id: DeclarationId): Declaration? = declarations.find(id)?.declaration

    /** TX-1 */
    fun create(requestId: RequestId, invoice: Invoice, by: Actor): CreateResult {
        val result = transactions.execute {
            val draft = newDraft(declarations.nextId(), invoice)
            val isNew = declarations.insert(draft, requestId, by, clock.now())
            if (isNew) CreateResult.Created(draft) else createdBefore(requestId, invoice)
        }
        if (result is CreateResult.Created) logState(result.draft)
        return result
    }

    private fun createdBefore(requestId: RequestId, invoice: Invoice): CreateResult {
        val stored = checkNotNull(declarations.find(requestId)) { "no declaration is ever deleted" }
        val isSame = stored.declaration.invoice == invoice
        return if (isSame) CreateResult.CreatedBefore(stored.declaration) else CreateResult.OtherInvoice
    }

    /** TX-2 */
    fun approve(id: DeclarationId, line: Int, approval: Approval): ApproveResult {
        val result = transactions.execute {
            val seen = declarations.find(id)
            when (val declaration = seen?.declaration) {
                null -> ApproveResult.NoDeclaration
                is Sent -> ApproveResult.AlreadyFiled(declaration)
                is Open -> approveOpen(seen, declaration, line, approval)
            }
        }
        if (result is ApproveResult.Approved) logState(result.declaration)
        return result
    }

    private fun approveOpen(seen: Stored, open: Open, line: Int, approval: Approval): ApproveResult {
        if (open.invoice.lines.none { it.number == line }) return ApproveResult.NoSuchLine
        val now = clock.now()
        val today = now.day()
        // Filled while the domain looks into the tariff, so it has what was really used, and nothing for a draft.
        val used = mutableListOf<TariffEntry>()
        val next = open.approve(line, approval, { code -> tariff.find(code)?.also(used::add) }, today)
        val tooNew = used.firstOrNull { it.source.fetchedOn > today }
        if (tooNew != null) return ApproveResult.TariffTooNew(tooNew.code, tooNew.source.fetchedOn, today)
        val isStored = declarations.update(seen, next, Person(approval.approvedBy), now)
        return if (isStored) ApproveResult.Approved(next) else ApproveResult.ChangedMeanwhile
    }

    /** TX-3. [confirmedTotal] is what the caller saw, and nothing is filed when it is another amount. */
    fun file(id: DeclarationId, confirmedTotal: Pence, by: Actor): FileResult {
        val result = transactions.execute {
            val seen = declarations.find(id)
            when (val declaration = seen?.declaration) {
                null -> FileResult.NoDeclaration
                is Draft, is NeedsBroker -> FileResult.NotReady(declaration)
                is Ready -> fileReady(seen, declaration, confirmedTotal, by)
                is Sent -> filedBefore(declaration, confirmedTotal)
            }
        }
        if (result is FileResult.Filed) logState(result.filing)
        return result
    }

    private fun fileReady(seen: Stored, ready: Ready, confirmedTotal: Pence, by: Actor): FileResult {
        val now = clock.now()
        val today = now.day()
        val assessment = ready.assessment
        if (assessment.on != today) return FileResult.OtherDay(assessment.on, today)
        if (assessment.total != confirmedTotal) return FileResult.OtherTotal(assessment.total)
        val filing = ready.file(now)
        if (!declarations.update(seen, filing, by, now)) return FileResult.ChangedMeanwhile
        sendOrders.insert(filing, now)
        return FileResult.Filed(filing)
    }

    private fun filedBefore(sent: Sent, confirmedTotal: Pence): FileResult {
        val sameTotal = sent.assessment.total == confirmedTotal
        return if (sameTotal) FileResult.FiledBefore(sent) else FileResult.FiledWithOtherTotal(sent)
    }
}

/** Days are in UTC everywhere, like the days of the tariff files. */
private fun Instant.day(): LocalDate = LocalDate.ofInstant(this, ZoneOffset.UTC)

private fun logState(declaration: Declaration) {
    log.info("declaration {} is now {}", declaration.id.value, declaration.toSnapshot().state)
}
