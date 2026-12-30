package dev.docket.service.proof

import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionOperations

internal class ServiceStopped : RuntimeException("the service was stopped right after a commit")

/** Like a service that ends at the worst moment: what was committed stays, and nothing after it happens. */
internal class StoppingTransactions(private val real: TransactionOperations) : TransactionOperations {
    /** Only the test thread that files uses it. */
    var stopsAfterNextCommit = false

    override fun <T> execute(action: TransactionCallback<T>): T {
        val result = real.execute(action)
        if (stopsAfterNextCommit) {
            stopsAfterNextCommit = false
            throw ServiceStopped()
        }
        return result
    }
}
