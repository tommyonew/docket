package dev.docket.service.office

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Lrn
import dev.docket.office.Course
import dev.docket.office.Faults
import dev.docket.office.OfficeServer
import dev.docket.office.SendFault
import dev.docket.office.Watcher
import dev.docket.service.store.EachState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Clock
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

internal fun lrn(id: Long) = Lrn(DeclarationId(id))

/** What the service sends for the declaration in the invented data. */
internal fun body(id: Long) =
    StoredMessage(Json.encodeToString(DeclarationMessage.serializer(), EachState(DeclarationId(id)).filing.toMessage()))

/** Only the fault that a test names, by the LRN and by how often it came. Everything else goes well. */
internal class NamedFaults : Faults {
    @Volatile
    var ofSending: (lrn: String, attempt: Int) -> SendFault? = { _, _ -> null }

    /** The LRN of each declaration that reached the office, also when the office then loses it. */
    val sent = CopyOnWriteArrayList<String>()

    /** Open as soon as the first one reached it. */
    val reached = CountDownLatch(1)

    override fun ofSending(lrn: String, attempt: Int): SendFault? {
        sent += lrn
        reached.countDown()
        return ofSending.invoke(lrn, attempt)
    }

    /** What the office decides about a declaration, and what goes wrong with its notices. */
    @Volatile
    var course: (lrn: String) -> Course = { Course(isRefused = false, fault = null) }

    override fun courseOf(lrn: String, copy: Int): Course = course(lrn)
}

/** The fake office of this repository, started on any free port. */
internal class InventedOffice(clock: Clock, watcher: Watcher = Watcher { _, _ -> }) : AutoCloseable {
    val faults = NamedFaults()
    private val server = OfficeServer(port = 0, clock, faults, watcher)
    private val http = HttpClient.newHttpClient()
    val url = "http://127.0.0.1:${server.address.port}"

    /** The declarations in the books, in the order of storing. The office does what is due before it answers. */
    fun books(): List<JsonElement> {
        val request = HttpRequest.newBuilder(URI("$url/books")).build()
        val answer = http.send(request, BodyHandlers.ofString()).body()
        return Json.parseToJsonElement(answer).jsonArray.map { it.jsonObject.getValue("declaration") }
    }

    override fun close() = server.close()
}
