package dev.docket.service.grpc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.dao.NonTransientDataAccessResourceException
import org.springframework.dao.RecoverableDataAccessException
import org.springframework.dao.TransientDataAccessException
import org.springframework.transaction.TransactionException

/**
 * JDBC blocks its thread, so [work] runs on one that may wait. Nothing in it suspends (trap T3).
 *
 * After these exceptions the same request can work later. A row that the database refuses is not one of them:
 * it would be refused again, so it stays an error of the program.
 */
internal suspend fun <T> inDatabase(work: () -> T): T = try {
    withContext(Dispatchers.IO) { work() }
} catch (_: TransactionException) {
    throw unavailable()
} catch (_: NonTransientDataAccessResourceException) {
    throw unavailable()
} catch (_: TransientDataAccessException) {
    throw unavailable()
} catch (_: RecoverableDataAccessException) {
    throw unavailable()
}
