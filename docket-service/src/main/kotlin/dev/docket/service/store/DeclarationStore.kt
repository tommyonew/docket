package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.Tariff
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock

/** What a caller can do with a declaration. Each change is one transaction, and the answer comes after its commit. */
@Component
class DeclarationStore(
    private val declarations: DeclarationRows,
    private val sendOrders: SendOrderRows,
    private val transactions: TransactionOperations,
    private val tariff: Tariff,
    private val clock: Clock,
) {
    fun find(id: DeclarationId): Declaration? = TODO("$id $declarations $sendOrders $transactions $tariff $clock")

    /** TX-1 */
    fun create(requestId: RequestId, invoice: Invoice, by: Actor): CreateResult = TODO("$requestId $invoice $by")

    /** TX-2 */
    fun approve(id: DeclarationId, line: Int, approval: Approval): ApproveResult = TODO("$id $line $approval")

    /** TX-3. [confirmedTotal] is what the caller saw, and nothing is filed when it is another amount. */
    fun file(id: DeclarationId, confirmedTotal: Pence, by: Actor): FileResult = TODO("$id $confirmedTotal $by")
}
