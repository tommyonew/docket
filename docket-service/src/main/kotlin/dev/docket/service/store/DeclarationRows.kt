package dev.docket.service.store

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

/** A declaration and the version that was read. A change is only stored while the row still has this version. */
data class Stored(val declaration: Declaration, val version: Int)

/**
 * The tables `declaration` and `history`. Every change of a declaration writes its history row too, so call this only
 * inside a transaction.
 */
@Repository
class DeclarationRows(private val jdbc: JdbcClient) {
    fun nextId(): DeclarationId = TODO("$jdbc")

    /** False when the request id is taken. Then nothing is stored. */
    fun insert(draft: Draft, requestId: RequestId, by: Actor, at: Instant): Boolean = TODO("$draft $requestId $by $at")

    fun find(id: DeclarationId): Stored? = TODO("$id")

    fun find(requestId: RequestId): Stored? = TODO("$requestId")

    /** False when someone else has changed the row since it was [seen]. Then nothing is stored. */
    fun update(seen: Stored, next: Declaration, by: Actor, at: Instant): Boolean = TODO("$seen $next $by $at")
}
