package dev.docket.office

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch

internal val START: Instant = Instant.parse("2026-12-28T03:00:00Z")

/** The declaration of SPEC.md 5.2, typed as a client sends it. */
internal fun declaration(lrn: String = "DK000000000123"): String =
    """
    { "lrn": "$lrn", "reference": "INV-7", "dutyPence": 75600, "vatPence": 227520,
      "lines": [
        { "line": 1, "code": "7612100000", "origin": "US", "documents": ["Y053"],
          "customsValuePence": 840000, "dutyPence": 50400, "vatPence": 180000 },
        { "line": 2, "code": "6113009000", "origin": "US", "documents": [],
          "customsValuePence": 210000, "dutyPence": 25200, "vatPence": 47520 } ] }
    """

/** The test moves it, and the thread of the office reads it. */
internal class MovedClock(@Volatile var time: Instant) : Clock() {
    override fun instant(): Instant = time
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = fixed(time, zone)
}

/** Only the faults that a test names, by the attempt. Everything else goes well. */
internal class NamedFaults : Faults {
    val sending = mutableMapOf<Int, SendFault>()
    var course = Course(isRefused = false, fault = null)
    var isBroken = false
    val copies = mutableListOf<Int>()

    /** Open as soon as the office has read a declaration. */
    val asked = CountDownLatch(1)

    override fun ofSending(lrn: String, attempt: Int): SendFault? {
        check(!isBroken) { "a broken plan" }
        asked.countDown()
        return sending[attempt]
    }

    override fun courseOf(lrn: String, copy: Int): Course = course.also { copies += copy }
}

internal class Answer(val status: Int, val body: String)

/** Sees only what comes over the network. */
internal class Client(private val office: OfficeServer) {
    private val http = HttpClient.newHttpClient()

    private fun request(path: String) =
        HttpRequest.newBuilder(URI("http", null, "127.0.0.1", office.address.port, null, null, null).resolve(path))

    private fun answerTo(request: HttpRequest): Answer =
        http.send(request, BodyHandlers.ofString()).let { Answer(it.statusCode(), it.body()) }

    /** The client gives up after [patience]. It is real time, and only a fault makes it pass. */
    fun send(body: String = declaration(), patience: Duration = Duration.ofSeconds(5)): Int =
        sendBytes(body.encodeToByteArray(), patience)

    fun sendBytes(body: ByteArray, patience: Duration = Duration.ofSeconds(5)): Int =
        answerTo(request("/declarations").POST(HttpRequest.BodyPublishers.ofByteArray(body)).timeout(patience).build())
            .status

    fun get(path: String): Answer = answerTo(request(path).timeout(Duration.ofSeconds(5)).build())

    fun books(): List<Entry> = get("/books").let {
        it.status shouldBe 200
        Json.decodeFromString(it.body)
    }

    fun notices(after: Long = 0): List<Notice> = get("/notices?after=$after").let {
        it.status shouldBe 200
        Json.decodeFromString(it.body)
    }
}

/** A running office with a clock that the test moves and the faults that it names. */
abstract class OfficeTest {
    internal val clock = MovedClock(START)
    internal val faults = NamedFaults()
    internal val office = OfficeServer(port = 0, clock, faults)
    internal val client = Client(office)

    @AfterEach
    fun stop() = office.close()
}
