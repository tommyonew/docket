package dev.docket.service.grpc

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Sent
import dev.docket.domain.declaration.toSnapshot
import dev.docket.domain.money.Pence
import dev.docket.service.explain.endedMeasuresAreMissing
import dev.docket.service.store.ApproveResult
import dev.docket.service.store.FileResult
import io.grpc.Status
import io.grpc.StatusException

/** The text travels in a header, and gRPC refuses all headers together above 8 KB. */
private const val MAX_TEXT = 500

private fun Status.saying(text: String): StatusException = withDescription(text.take(MAX_TEXT)).asException()

/** What a value of the request breaks. */
internal fun invalid(text: String): StatusException = Status.INVALID_ARGUMENT.saying(text)

internal fun noDeclaration(id: DeclarationId): StatusException =
    Status.NOT_FOUND.saying("declaration ${id.value} does not exist")

internal fun noSuchLine(id: DeclarationId, line: Int): StatusException =
    Status.NOT_FOUND.saying("declaration ${id.value} has no line $line")

internal fun otherInvoice(): StatusException =
    Status.ALREADY_EXISTS.saying("the request id was used with another invoice")

internal fun alreadyFiled(declaration: Sent): StatusException =
    Status.FAILED_PRECONDITION.saying("declaration ${declaration.id.value} is already filed")

internal fun notReady(declaration: Open): StatusException = Status.FAILED_PRECONDITION.saying(
    "declaration ${declaration.id.value} is ${declaration.toSnapshot().state} and cannot be filed yet",
)

internal fun otherTotal(id: DeclarationId, confirmed: Pence, total: Pence): StatusException =
    Status.FAILED_PRECONDITION.saying(
        "the total of declaration ${id.value} is ${total.value} pence and not ${confirmed.value}. Nothing was filed.",
    )

/** A caller that lost the first answer must learn here that the filing did happen. */
internal fun filedWithOtherTotal(declaration: Sent, confirmed: Pence): StatusException =
    Status.FAILED_PRECONDITION.saying(
        "declaration ${declaration.id.value} is already filed with a total of " +
            "${declaration.assessment.total.value} pence and not ${confirmed.value}. This request changed nothing.",
    )

/** Only a new approval assesses the declaration for today. */
internal fun otherDay(id: DeclarationId, days: FileResult.OtherDay): StatusException =
    Status.FAILED_PRECONDITION.saying(
        "declaration ${id.value} was assessed on ${days.assessedOn}, and today is ${days.today}. " +
            "Nothing was filed. Approve any line again, and confirm the new total.",
    )

/** The clock or the file is wrong, and the caller can repair neither. */
internal fun tariffTooNew(found: ApproveResult.TariffTooNew): StatusException = Status.FAILED_PRECONDITION.saying(
    "there is no assessment for ${found.today}. ${endedMeasuresAreMissing(found.code, found.fetchedOn)} " +
        "Nothing was stored.",
)

internal fun changedMeanwhile(id: DeclarationId): StatusException =
    Status.ABORTED.saying("someone changed declaration ${id.value} at the same time. Read it again.")

internal fun unavailable(): StatusException =
    Status.UNAVAILABLE.saying("the database cannot be used right now. Send the same request again.")
