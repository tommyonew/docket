package dev.docket.service.work

import dev.docket.service.office.OfficeAddress
import dev.docket.service.office.OfficeClient
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.SendOrderStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.support.TransactionOperations
import java.net.URI
import java.time.Clock
import java.time.Duration

/** The settings of SPEC.md 5.5 for filing. One that would break a guarantee stops the start. */
@Configuration
class FilingConfiguration {
    @Bean
    fun officeClient(
        @Value("\${docket.office.url}") url: String,
        @Value("\${docket.office.timeout}") timeout: Duration,
    ): OfficeClient = OfficeClient(OfficeAddress(URI.create(url)), timeout)

    @Bean
    fun sendOrderStore(
        rows: SendOrderRows,
        transactions: TransactionOperations,
        clock: Clock,
        @Value("\${docket.filing.lease}") lease: Duration,
        @Value("\${docket.office.timeout}") timeout: Duration,
    ): SendOrderStore {
        require(lease > timeout.multipliedBy(2)) {
            "the lease of $lease must be longer than a question and a sending, which can take $timeout each"
        }
        return SendOrderStore(rows, transactions, clock, lease)
    }

    @Bean
    fun filingWorker(
        orders: SendOrderStore,
        office: OfficeClient,
        clock: Clock,
        @Value("\${docket.filing.at-once}") atOnce: Int,
    ): FilingWorker = FilingWorker(orders, office, clock, atOnce)

    @Bean
    fun filingTimer(worker: FilingWorker, @Value("\${docket.filing.tick}") tick: Duration): WorkTimer =
        WorkTimer("filing", tick) { worker.sendDue() }
}
