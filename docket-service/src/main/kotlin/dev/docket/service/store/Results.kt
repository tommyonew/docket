package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Sent
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import java.time.LocalDate

/** Only [Created] has stored something. The same is true for [ApproveResult.Approved] and [FileResult.Filed]. */
sealed interface CreateResult {
    data class Created(val draft: Draft) : CreateResult

    /** The same request came before. The declaration may have moved on since then. */
    data class CreatedBefore(val declaration: Declaration) : CreateResult

    /** The request id belongs to a declaration with another invoice. */
    data object OtherInvoice : CreateResult
}

sealed interface ApproveResult {
    data class Approved(val declaration: Open) : ApproveResult

    data class AlreadyFiled(val declaration: Sent) : ApproveResult

    data object NoDeclaration : ApproveResult

    data object NoSuchLine : ApproveResult

    /** Nothing is stored. The file is from after [today], so measures that ended in between are not in it. */
    data class TariffTooNew(val code: CommodityCode, val fetchedOn: LocalDate, val today: LocalDate) : ApproveResult

    /** Someone else was faster. The caller must read the declaration again. */
    data object ChangedMeanwhile : ApproveResult
}

sealed interface FileResult {
    data class Filed(val filing: Filing) : FileResult

    /** Filed by an earlier request with the same total, so a caller that lost the answer can ask again. */
    data class FiledBefore(val declaration: Sent) : FileResult

    data class NotReady(val declaration: Open) : FileResult

    /** Nothing is filed, because the caller confirmed another total than [total]. */
    data class OtherTotal(val total: Pence) : FileResult

    /** It was filed before, and its total is not the one that the caller confirmed now. */
    data class FiledWithOtherTotal(val declaration: Sent) : FileResult

    /** The tariff can change every day, so an assessment is only good for filing on its own day. */
    data class OtherDay(val assessedOn: LocalDate, val today: LocalDate) : FileResult

    data object NoDeclaration : FileResult

    /** Someone else was faster. The caller must read the declaration again. */
    data object ChangedMeanwhile : FileResult
}
