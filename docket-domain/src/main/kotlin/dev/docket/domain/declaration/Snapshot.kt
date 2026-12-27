package dev.docket.domain.declaration

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.Reason
import java.time.Instant

/** The names that the database uses. */
public enum class State { DRAFT, NEEDS_BROKER, READY, FILING, ACCEPTED, RELEASED, REFUSED }

/** A declaration as one row of the database, where a state without a value has null. Anybody can make a snapshot. */
public data class DeclarationSnapshot(
    val id: DeclarationId,
    val state: State,
    val invoice: Invoice,
    val approvals: Map<Int, Approval>,
    val reasons: List<Reason>? = null,
    val assessment: Assessment? = null,
    val lrn: String? = null,
    val filedAt: Instant? = null,
    val mrn: Mrn? = null,
    val acceptedAt: Instant? = null,
    val releasedAt: Instant? = null,
    val problems: List<String>? = null,
)

public fun Declaration.toSnapshot(): DeclarationSnapshot = TODO()

/** The only way back from the database. A row that does not fit its state is an error, and never a declaration. */
public fun DeclarationSnapshot.toDeclaration(): Declaration = TODO()
