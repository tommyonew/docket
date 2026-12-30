package dev.docket.service.store

import dev.docket.domain.declaration.Sent
import dev.docket.service.office.NewNotice
import dev.docket.service.office.NoticeId
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock

/** What became of a notice. */
sealed interface ApplyResult {
    data class Moved(val declaration: Sent) : ApplyResult

    data object Repeated : ApplyResult

    /** It still waits for an earlier one. */
    data object TooEarly : ApplyResult

    data class Conflict(val why: String) : ApplyResult

    /** Another reader was faster. */
    data object DoneBefore : ApplyResult
}

/** The notices of the office: first they are stored, and then each one is applied on its own. */
@Component
class NoticeStore(
    private val notices: NoticeRows,
    private val declarations: DeclarationRows,
    private val sendOrders: SendOrderRows,
    private val transactions: TransactionOperations,
    private val clock: Clock,
) {
    /** The number of the last notice that is stored. */
    fun cursor(): Long = TODO("$notices $declarations $sendOrders $transactions $clock")

    /** TX-6 */
    fun collect(page: List<NewNotice>): Unit = TODO("$page")

    /** Those of one declaration together, in the order in which they came. */
    fun waiting(): List<List<NoticeId>> = TODO()

    /** TX-7 */
    fun apply(id: NoticeId): ApplyResult = TODO("$id")
}
