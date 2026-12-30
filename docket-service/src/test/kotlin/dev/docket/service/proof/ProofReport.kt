package dev.docket.service.proof

import dev.docket.domain.declaration.State
import dev.docket.domain.declaration.toSnapshot
import dev.docket.office.Incident
import java.time.Duration

/** One error can lead to hundreds of findings, and the first ones say enough. */
private const val MOST_FINDINGS = 10

/** What one round did, in numbers. */
internal class RoundResult(
    val seed: Long,
    val isStopped: Boolean,
    evidence: Evidence,
    val findings: List<Finding>,
    val time: Duration,
) {
    val declarations = evidence.declarations.size
    val states: Map<State, Int> = evidence.declarations.groupingBy { it.declaration.toSnapshot().state }.eachCount()
    val withPerson = evidence.orders.count { it.status == "WITH_PERSON" }
    val inBooks = evidence.books.size
    val incidents: Map<Incident, Int> = evidence.seen.groupingBy { it.incident }.eachCount()
}

/** All rounds together. A run in which something never happened proves nothing about it. */
internal class ProofReport(
    private val rounds: List<RoundResult>,
    private val machine: String,
    private val commit: String,
) {
    private fun incidents(incident: Incident) = rounds.sumOf { it.incidents[incident] ?: 0 }

    private fun states(state: State) = rounds.sumOf { it.states[state] ?: 0 }

    private val totals: List<Pair<String, Int>> =
        Incident.entries.map { it.text to incidents(it) } + listOf(
            "released" to states(State.RELEASED),
            "refused by the office" to states(State.REFUSED),
            "never filed, because a broker must decide" to states(State.NEEDS_BROKER),
            "filed, and then given to a person after the 24 hours" to rounds.sumOf { it.withPerson },
        )

    /** Empty when everything that the proof is about has happened. */
    fun neverHappened(): List<String> = totals.filter { it.second == 0 }.map { it.first }

    fun text(): String = buildString {
        appendLine("${rounds.size} rounds, ${rounds.sumOf { it.declarations }} declarations, commit $commit")
        appendLine(machine)
        appendLine()
        appendLine("| Seed | Three days stopped | Declarations | In the books | With a person | Findings | Seconds |")
        appendLine("| --- | --- | --- | --- | --- | --- | --- |")
        rounds.forEach { round ->
            val stop = if (round.isStopped) "yes" else "no"
            val counts = listOf(round.declarations, round.inBooks, round.withPerson, round.findings.size)
            appendLine("| ${round.seed} | $stop | ${counts.joinToString(" | ")} | ${round.time.toSeconds()} |")
        }
        appendLine()
        appendLine("| What happened | How often |")
        appendLine("| --- | --- |")
        totals.forEach { (what, count) -> appendLine("| $what | $count |") }
        rounds.filter { it.findings.isNotEmpty() }.forEach { round ->
            appendLine()
            appendLine("Seed ${round.seed} has ${round.findings.size} findings:")
            round.findings.take(MOST_FINDINGS).forEach { appendLine("- $it") }
        }
    }
}
