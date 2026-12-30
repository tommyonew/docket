package dev.docket.service.proof

import dev.docket.domain.declaration.DeclarationId
import dev.docket.office.Incident
import dev.docket.service.store.EachState
import dev.docket.service.store.Stored
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.time.Duration
import dev.docket.office.Filing as Booked

class ProofReportTest {
    private val states = EachState(DeclarationId(1))
    private val body = Booked("DK000000000001", "INV-7", 1, 2, emptyList())
    private val everything = Evidence(
        told = emptyList(),
        declarations = listOf(states.released, states.refused, states.needsBroker, states.filing).map { Stored(it, 1) },
        orders = listOf("RECEIVED", "WITH_PERSON").map { OrderEvidence("DK000000000001", body, it) },
        books = listOf(body, body, body),
        history = emptyMap(),
        notices = emptyList(),
        seen = emptyList(),
    )
    private val twiceEach = Incident.entries.associateWith { 2 }

    private fun report(evidence: Evidence, incidents: Map<Incident, Int>): ProofReport {
        val findings = listOf(Finding(Check.A2, "planted"))
        val seen = incidents.flatMap { (incident, times) -> List(times) { Seen("DK000000000001", incident) } }
        val round = RoundResult(3, isStopped = true, evidence.copy(seen = seen), findings, Duration.ofSeconds(12))
        return ProofReport(listOf(round, round), "this machine", "abc1234")
    }

    @Test
    fun `a run in which everything happened proves something`() {
        report(everything, twiceEach).neverHappened() shouldBe emptyList()
    }

    @Test
    fun `each fault, a refused copy, each end and each way to a person must happen`() {
        Incident.entries.forEach { incident ->
            report(everything, twiceEach - incident).neverHappened() shouldBe listOf(incident.text)
        }
        everything.declarations.dropLast(1).zip(
            listOf("released", "refused by the office", "never filed, because a broker must decide"),
        ).forEach { (declaration, name) ->
            val without = everything.copy(declarations = everything.declarations - declaration)
            report(without, twiceEach).neverHappened() shouldBe listOf(name)
        }
        report(everything.copy(orders = everything.orders.take(1)), twiceEach).neverHappened() shouldBe
            listOf("filed, and then given to a person after the 24 hours")
        report(everything, emptyMap()).neverHappened().size shouldBe 9
    }

    @Test
    fun `the report has one row for each round and the sums over all of them`() {
        val text = report(everything, twiceEach).text()
        text shouldContain "2 rounds, 8 declarations, commit abc1234\nthis machine\n"
        text shouldContain "| 3 | yes | 4 | 3 | 1 | 1 | 12 |"
        text shouldContain "| a second copy is refused | 4 |"
        text shouldContain "Seed 3 has 1 findings:\n- A2: planted\n"
    }
}
