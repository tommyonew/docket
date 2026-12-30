package dev.docket.service.grpc

import dev.docket.service.describe
import io.grpc.StatusException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.core.NestedRuntimeException
import org.springframework.dao.NonTransientDataAccessResourceException
import org.springframework.dao.RecoverableDataAccessException
import org.springframework.dao.TransientDataAccessException
import org.springframework.transaction.TransactionException

private val log = LoggerFactory.getLogger("dev.docket.service.grpc.InDatabase")

/**
 * JDBC blocks its thread, so [work] runs on one that may wait. Nothing in it suspends (trap T3).
 *
 * After these exceptions the same request can work later. A row that the database refuses is not one of them:
 * it would be refused again, so it stays an error of the program.
 */
internal suspend fun <T> inDatabase(work: () -> T): T = try {
    withContext(Dispatchers.IO) { work() }
} catch (error: TransactionException) {
    throw cannotUse(error)
} catch (error: NonTransientDataAccessResourceException) {
    throw cannotUse(error)
} catch (error: TransientDataAccessException) {
    throw cannotUse(error)
} catch (error: RecoverableDataAccessException) {
    throw cannotUse(error)
}

private fun cannotUse(error: NestedRuntimeException): StatusException {
    log.warn("the database cannot be used: {}", describe(error))
    return unavailable()
}
