package dev.docket.service.work

import dev.docket.service.office.OfficeClient
import dev.docket.service.store.SendOrderStore
import java.time.Clock

/** Brings every filed declaration to the office, each one once (SPEC.md 5.3). */
class FilingWorker(
    private val orders: SendOrderStore,
    private val office: OfficeClient,
    private val clock: Clock,
    private val atOnce: Int,
) {
    /** Works until nothing is due. */
    suspend fun sendDue(): Unit = TODO("$orders $office $clock $atOnce")
}
