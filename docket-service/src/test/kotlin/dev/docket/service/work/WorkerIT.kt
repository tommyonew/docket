package dev.docket.service.work

import dev.docket.service.office.InventedOffice
import dev.docket.service.office.OfficeAddress
import dev.docket.service.office.OfficeClient
import dev.docket.service.store.SendOrderIT
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import java.net.URI
import java.time.Duration

internal val PATIENT: Duration = Duration.ofSeconds(5)
internal val IMPATIENT: Duration = Duration.ofSeconds(1)

/** The worker with the real database and the fake office over the network. Only the clock is the one of the test. */
abstract class WorkerIT : SendOrderIT() {
    internal val office = InventedOffice(clock)

    @AfterEach
    fun stopOffice() = office.close()

    protected fun client(timeout: Duration = PATIENT, url: String = office.url) =
        OfficeClient(OfficeAddress(URI(url)), timeout)

    protected fun worker(timeout: Duration = PATIENT) = worker(client(timeout))

    protected fun worker(client: OfficeClient) = FilingWorker(orders, client, clock, atOnce = 4)

    protected fun work(timeout: Duration = PATIENT) = runBlocking { worker(timeout).sendDue() }
}
