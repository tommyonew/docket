package dev.docket.office

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.IOException
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.Executors

private const val SEED = 7L

class SameSeedTest {
    /** What the client got for each LRN, and what the office stored and sent. */
    private data class Run(val answers: Map<String, Int?>, val stored: Set<String>, val notices: Set<String>)

    /** A slow request would only make the client wait for nothing. */
    private val lrns = (1..200).map { "DK" + "$it".padStart(12, '0') }
        .filter { FaultPlan(SEED).ofSending(it, attempt = 1) !is SendFault.Slow }

    private fun run(lrns: List<String>): Run {
        val clock = MovedClock(START)
        val four = Executors.newFixedThreadPool(4)
        return OfficeServer(port = 0, clock, FaultPlan(SEED)).use { office ->
            val client = Client(office)
            val requests = lrns.map { Callable { it to statusOrNull(client, it) } }
            val answers = four.invokeAll(requests).associate { it.get() }
            four.shutdown()
            clock.time = START + Duration.ofSeconds(30)
            val notices = (client.notices() + client.notices(after = 100)).map { "${it.lrn} ${it.kind}" }
            Run(answers, client.books().map { it.declaration.lrn }.toSet(), notices.toSet())
        }
    }

    private fun statusOrNull(client: Client, lrn: String): Int? = try {
        client.send(declaration(lrn))
    } catch (_: IOException) {
        null
    }

    @Test
    fun `the same seed gives the same run, also with four requests at a time in another order`() {
        val first = run(lrns)
        first.answers.values.toSet() shouldContainAll setOf(202, 500, null)
        run(lrns.reversed()) shouldBe first
    }
}
