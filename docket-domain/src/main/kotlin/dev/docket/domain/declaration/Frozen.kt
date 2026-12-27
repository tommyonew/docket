package dev.docket.domain.declaration

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.Reason

/*
 * A read-only List can still be the MutableList of somebody else. So everything that comes into a declaration is copied
 * on the way in. The builders of Kotlin give collections that refuse a change, also after a cast.
 */

internal fun <T> List<T>.frozen(): List<T> = buildList { addAll(this@frozen) }

private fun <T> Set<T>.frozen(): Set<T> = buildSet { addAll(this@frozen) }

internal fun Invoice.frozen(): Invoice = copy(lines = lines.frozen())

internal fun Map<Int, Approval>.frozen(): Map<Int, Approval> = buildMap {
    this@frozen.forEach { (line, approval) -> put(line, approval.copy(documents = approval.documents.frozen())) }
}

internal fun Assessment.frozen(): Assessment {
    val copies = lines.map { it.copy(steps = it.steps.frozen(), reliefsNotClaimed = it.reliefsNotClaimed.frozen()) }
    return copy(lines = copies.frozen())
}

internal fun List<Reason>.frozenReasons(): List<Reason> = map { it.frozen() }.frozen()

/** Names every kind, so that the compiler asks about a new one, which could have a collection too. */
private fun Reason.frozen(): Reason = when (this) {
    is Reason.DocumentMissing -> copy(oneOf = oneOf.frozen())

    is Reason.CodeNotFound, is Reason.NotDeclarable, is Reason.NoSingleBaseDuty, is Reason.NoSingleVat,
    is Reason.DutyNotInPercent, is Reason.UnknownMeasure, is Reason.AmountTooLarge,
    -> this
}
