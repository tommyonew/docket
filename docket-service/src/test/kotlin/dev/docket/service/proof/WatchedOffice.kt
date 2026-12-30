package dev.docket.service.proof

import dev.docket.office.Entry
import dev.docket.office.FaultPlan
import dev.docket.office.OfficeServer
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Clock
import java.util.concurrent.ConcurrentLinkedQueue

/** The fake office with the faults of a seed. It keeps what no client can see. */
internal class WatchedOffice(clock: Clock, seed: Long) : AutoCloseable {
    private val incidents = ConcurrentLinkedQueue<Seen>()
    private val server = OfficeServer(port = 0, clock, FaultPlan(seed)) { lrn, incident ->
        incidents += Seen(lrn, incident)
    }
    private val http = HttpClient.newHttpClient()
    val url = "http://127.0.0.1:${server.address.port}"

    val seen: List<Seen> get() = incidents.toList()

    /** The office has one thread. So when it answers this, it has read everything that was sent before. */
    fun books(): List<Entry> {
        val request = HttpRequest.newBuilder(URI("$url/books")).build()
        return Json.decodeFromString(http.send(request, BodyHandlers.ofString()).body())
    }

    override fun close() = server.close()
}
