package dev.docket.service.work

import com.sun.net.httpserver.HttpServer
import dev.docket.office.SendFault
import dev.docket.service.office.OfficeAddress
import dev.docket.service.office.OfficeClient
import dev.docket.service.store.LEASE
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Several orders at the same time, and several workers. */
class SeveralOrdersIT : WorkerIT() {
    @Test
    fun `two workers at the same time send each order once`() {
        val filed = (1..10).map { filed("r-$it").text }
        runBlocking { repeat(2) { launch(Dispatchers.Default) { worker().sendDue() } } }
        office.faults.sent shouldContainExactlyInAnyOrder filed
        statuses() shouldBe filed.map { "RECEIVED" }
    }

    @Test
    fun `four orders are sent side by side, and none waits for the answer to another`() {
        val filed = (1..4).map { filed("r-$it") }
        val allFour = CyclicBarrier(4)
        val threads = Executors.newFixedThreadPool(4)
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.executor = threads
        // It answers only when all four are there. Otherwise each connection breaks, and no order is received.
        server.createContext("/") { exchange ->
            exchange.use {
                allFour.await(4, TimeUnit.SECONDS)
                it.sendResponseHeaders(202, -1)
            }
        }
        server.start()
        try {
            val client = OfficeClient(OfficeAddress(URI("http://127.0.0.1:${server.address.port}")), PATIENT)
            runBlocking { worker(client).sendDue() }
        } finally {
            server.stop(0)
            threads.shutdownNow()
        }
        statuses() shouldBe filed.map { "RECEIVED" }
    }

    @Test
    fun `at most four orders are on their way at the same time, and all get their turn`() {
        val filed = (1..6).map { filed("r-$it") }
        val onTheirWay = CopyOnWriteArrayList<Int>()
        office.faults.ofSending = { _, _ ->
            onTheirWay += jdbc.sql("SELECT count(*) FROM send_order WHERE leased_until IS NOT NULL")
                .query(Int::class.java).single()
            null
        }
        work()
        onTheirWay.first() shouldBe 4
        onTheirWay.max() shouldBe 4
        statuses() shouldBe filed.map { "RECEIVED" }
    }

    @Test
    fun `an order that the office does not take stops no other one`() {
        val filed = (1..5).map { filed("r-$it") }
        office.faults.ofSending = { lrn, _ -> SendFault.Failure.takeIf { lrn == filed[1].text } }
        work()
        statuses() shouldBe listOf("RECEIVED", "WAITING", "RECEIVED", "RECEIVED", "RECEIVED")
    }

    @Test
    fun `an order whose result cannot be stored stops no other one, and is not sent again`() {
        val filed = (1..5).map { filed("r-$it") }
        jdbc.sql(
            """
            CREATE FUNCTION planted() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN
                IF NEW.lrn = ''${filed[1].text}'' AND NEW.leased_until IS NULL THEN RAISE EXCEPTION ''planted''; END IF;
                RETURN NEW; END'
            """,
        ).update()
        jdbc.sql("CREATE TRIGGER planted BEFORE UPDATE ON send_order FOR EACH ROW EXECUTE FUNCTION planted()").update()
        work()
        statuses() shouldBe listOf("RECEIVED", "WAITING", "RECEIVED", "RECEIVED", "RECEIVED")
        removePlantedError()
        passes(LEASE)
        work()
        statuses() shouldBe filed.map { "RECEIVED" }
        office.faults.sent.size shouldBe 5
    }
}
