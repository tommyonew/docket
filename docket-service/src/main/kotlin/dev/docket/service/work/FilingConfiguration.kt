package dev.docket.service.work

import dev.docket.service.office.OfficeClient
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.SendOrderStore
import org.springframework.transaction.support.TransactionOperations
import java.time.Clock
import java.time.Duration

class FilingConfiguration {
    fun officeClient(url: String, timeout: Duration): OfficeClient = TODO("$url $timeout")

    fun sendOrderStore(
        rows: SendOrderRows,
        transactions: TransactionOperations,
        clock: Clock,
        lease: Duration,
        timeout: Duration,
    ): SendOrderStore = TODO("$rows $transactions $clock $lease $timeout")

    fun filingWorker(orders: SendOrderStore, office: OfficeClient, clock: Clock, atOnce: Int): FilingWorker =
        TODO("$orders $office $clock $atOnce")

    fun filingTimer(worker: FilingWorker, tick: Duration): WorkTimer = TODO("$worker $tick")
}
