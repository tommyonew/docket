package dev.docket.office

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** What the office tells whoever started it. */
class IncidentsTest {
    private val clock = MovedClock(START)
    private val faults = NamedFaults()
    private val told = CopyOnWriteArrayList<Pair<String, Incident>>()
    private val office = OfficeServer(port = 0, clock, faults) { lrn, incident -> told += lrn to incident }
    private val client = Client(office)

    @AfterEach
    fun stop() = office.close()

    private fun send(lrn: String, patience: Duration = Duration.ofSeconds(5)) {
        try {
            client.send(declaration(lrn), patience)
        } catch (_: IOException) {
            // Some of the faults close the connection.
        }
    }

    @Test
    fun `a declaration that goes well is nothing to tell`() {
        send("A")
        clock.time = START + Duration.ofHours(7)
        client.notices().size shouldBe 2
        told shouldBe emptyList()
    }

    @Test
    fun `B1, B2, B4 and B5 are told with the LRN, each as itself`() {
        faults.sending[1] = SendFault.LostRequest
        send("A")
        faults.sending[1] = SendFault.LostAnswer
        send("B")
        faults.sending[1] = SendFault.Failure
        send("C")
        faults.sending[1] = SendFault.FailureAfterStoring
        send("D")
        told shouldBe listOf(
            "A" to Incident.REQUEST_LOST,
            "B" to Incident.ANSWER_LOST,
            "C" to Incident.FAILURE,
            "D" to Incident.FAILURE_AFTER_STORING,
        )
    }

    @Test
    fun `B3 is told at once, and again when the slow request is refused because its copy was faster`() {
        faults.sending[1] = SendFault.Slow(Duration.ofSeconds(40))
        send("A", patience = Duration.ofSeconds(1))
        told shouldBe listOf("A" to Incident.SLOW)
        send("A")
        told.size shouldBe 1
        clock.time = START + Duration.ofSeconds(40)
        client.books().size shouldBe 1
        told shouldBe listOf("A" to Incident.SLOW, "A" to Incident.COPY_REFUSED)
    }

    @Test
    fun `a copy that gets the answer 409 is told too`() {
        send("A")
        send("A")
        told shouldBe listOf("A" to Incident.COPY_REFUSED)
    }

    @Test
    fun `B6 to B8 are told when the declaration is stored`() {
        listOf("A", "B", "C").zip(NoticeFault.entries).forEach { (lrn, fault) ->
            faults.course = Course(isRefused = false, fault)
            send(lrn)
        }
        told shouldBe listOf(
            "A" to Incident.NOTICE_TWICE,
            "B" to Incident.RELEASED_FIRST,
            "C" to Incident.NOTICE_LATE,
        )
    }

    @Test
    fun `B7 changes nothing for a refused declaration, so it is not told`() {
        faults.course = Course(isRefused = true, NoticeFault.RELEASED_FIRST)
        send("A")
        told shouldBe emptyList()
    }
}
