package dev.docket.service.office

import com.sun.net.httpserver.HttpServer
import dev.docket.office.SendFault
import dev.docket.service.store.NOW
import dev.docket.service.store.TestClock
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.URI
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** The client against the fake office over the network, and against servers that answer what a test wants. */
class OfficeClientTest {
    private val office = InventedOffice(TestClock(NOW))

    /** What came to a server that is not the fake office. */
    private val bodies = CopyOnWriteArrayList<String>()

    @AfterEach
    fun stop() = office.close()

    private fun client(url: String = office.url, timeout: Duration = Duration.ofSeconds(5)) =
        OfficeClient(OfficeAddress(URI(url)), timeout)

    private fun send(fault: SendFault? = null, timeout: Duration = Duration.ofSeconds(5)): SendResult {
        office.faults.ofSending = { _, _ -> fault }
        return runBlocking { client(timeout = timeout).send(body(123)) }
    }

    private fun ask(): AskResult = runBlocking { client().ask(lrn(123)) }

    @Test
    fun `a declaration arrives as it was sent, and then the office knows it`() {
        ask() shouldBe AskResult.NeverHeardOfIt
        send() shouldBe SendResult.Received
        ask() shouldBe AskResult.Found
        office.books() shouldBe listOf(officeMessage("DK000000000123"))
    }

    @Test
    fun `a copy that the office refuses counts as received, because the office has the first one`() {
        send()
        send() shouldBe SendResult.Received
        office.books().size shouldBe 1
    }

    @Test
    fun `a body that the office cannot read is no reason to try again`() {
        runBlocking { client().send(StoredMessage("{}")) } shouldBe SendResult.NotReadable
    }

    @Test
    fun `the body goes out as it is, letter by letter`() {
        val body = "{ \"b\": 1,  \"a\":\t\"é\" }"
        answering(202) { runBlocking { it.send(StoredMessage(body)) } }
        bodies.first() shouldBe body
    }

    @Test
    fun `a proxy in the settings of the computer gets nothing`() {
        val before = ProxySelector.getDefault()
        val free = ServerSocket(0, 1, THIS_COMPUTER).use { it.localPort }
        ProxySelector.setDefault(ProxySelector.of(InetSocketAddress(THIS_COMPUTER, free)))
        try {
            send() shouldBe SendResult.Received
        } finally {
            ProxySelector.setDefault(before)
        }
    }

    @Test
    fun `a broken connection is unclear, whether the office has stored it or not`() {
        val broken = SendResult.Unclear("the connection broke before an answer came")
        send(SendFault.LostRequest) shouldBe broken
        ask() shouldBe AskResult.NeverHeardOfIt
        send(SendFault.LostAnswer) shouldBe broken
        ask() shouldBe AskResult.Found
    }

    @Test
    fun `a slow office is unclear when the time is over`() {
        send(SendFault.Slow(Duration.ofSeconds(40)), timeout = Duration.ofSeconds(1)) shouldBe
            SendResult.Unclear("no answer within 1 s")
        office.faults.sent shouldBe listOf("DK000000000123")
    }

    @Test
    fun `an answer that never comes or never ends is unclear, and its connection is closed`() {
        listOf("", "HTTP/1.1 202 Accepted\r\nContent-Length: 9\r\n\r\n").forEach { start ->
            HangingOffice(start).use { hanging ->
                val client = client(hanging.url, Duration.ofSeconds(1))
                runBlocking { client.send(body(123)) } shouldBe SendResult.Unclear("no answer within 1 s")
                hanging.connectionEnded.await(3, TimeUnit.SECONDS) shouldBe true
            }
        }
    }

    @Test
    fun `a request that is cancelled closes its connection at once`() {
        HangingOffice(start = "").use { hanging ->
            runBlocking {
                val sending = launch(Dispatchers.IO) { client(hanging.url, Duration.ofSeconds(30)).send(body(123)) }
                hanging.reached.await(10, TimeUnit.SECONDS) shouldBe true
                sending.cancelAndJoin()
            }
            hanging.connectionEnded.await(3, TimeUnit.SECONDS) shouldBe true
        }
    }

    @Test
    fun `an office that is not there is unclear`() {
        val free = ServerSocket(0, 1, THIS_COMPUTER).use { it.localPort }
        val alone = client("http://127.0.0.1:$free")
        runBlocking { alone.send(body(123)) } shouldBe SendResult.Unclear("the office cannot be reached")
        runBlocking { alone.ask(lrn(123)) } shouldBe AskResult.Unclear("the office cannot be reached")
    }

    @Test
    fun `only the answers of the spec mean something, and every other one is unclear`() {
        val statuses = listOf(200, 202, 204, 301, 400, 401, 404, 409, 429, 500, 503)
        val answers = statuses.associateWith { status ->
            answering(status) { runBlocking { it.send(body(123)) to it.ask(lrn(123)) } }
        }
        answers.filterValues { it.first == SendResult.Received }.keys shouldBe setOf(202, 409)
        answers.filterValues { it.first == SendResult.NotReadable }.keys shouldBe setOf(400)
        answers.filterValues { it.second == AskResult.Found }.keys shouldBe setOf(200)
        answers.filterValues { it.second == AskResult.NeverHeardOfIt }.keys shouldBe setOf(404)
        answers.getValue(503) shouldBe
            (SendResult.Unclear("the office answered 503") to AskResult.Unclear("the office answered 503"))
    }

    @Test
    fun `a redirect is not followed, because nobody has checked the address in it`() {
        val answer = answering(307, location = "${office.url}/declarations") { runBlocking { it.send(body(123)) } }
        answer shouldBe SendResult.Unclear("the office answered 307")
        office.faults.sent shouldBe emptyList()
    }

    /** A server that gives every request the same answer. */
    private fun <T> answering(status: Int, location: String = "/", use: (OfficeClient) -> T): T {
        val server = HttpServer.create(InetSocketAddress(THIS_COMPUTER, 0), 0)
        server.createContext("/") { exchange ->
            exchange.use {
                bodies += it.requestBody.readBytes().decodeToString()
                it.responseHeaders.add("Location", location)
                it.sendResponseHeaders(status, -1)
            }
        }
        server.start()
        return try {
            use(client("http://127.0.0.1:${server.address.port}"))
        } finally {
            server.stop(0)
        }
    }
}
