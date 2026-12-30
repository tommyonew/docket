package dev.docket.service.proof

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import dev.docket.service.store.DatabaseIT
import dev.docket.service.tariff.TariffReader
import io.kotest.matchers.collections.shouldBeEmpty
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * SPEC.md 7.1. `make proof` runs it, and no gate does. Every third round stops the service for three days while answers
 * are missing.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FilingProof : DatabaseIT() {
    private val root = Path.of(System.getProperty("docket.root"))
    private val tariff = TariffReader(root.resolve("tariff"))
    private val rounds = mutableListOf<RoundResult>()

    init {
        // Every change is a line in the log, and here there are thousands.
        (LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger).level = Level.ERROR
    }

    /** The answer goes on with the name of the package. */
    private fun postgresVersion(): String =
        jdbc.sql("SHOW server_version").query(String::class.java).single().substringBefore(' ')

    private fun seeds(): List<Long> = (1L..System.getProperty("docket.proof.seeds", "3").toLong()).toList()

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    fun `every declaration is filed once and none is forgotten`(seed: Long) {
        val start = Instant.now()
        val isStopped = seed % 3 == 0L
        ProofRound(seed, isStopped, jdbc, transactions, tariff).use { round ->
            val evidence = round.run()
            val findings = Audit(evidence, tariff).findings()
            val time = Duration.between(start, Instant.now())
            rounds += RoundResult(seed, isStopped, evidence, findings, time)
            findings.shouldBeEmpty()
        }
    }

    @AfterAll
    fun `a run in which something never happened proves nothing`() {
        val machine = "${LocalDate.now()}, ${System.getProperty("os.name")} ${System.getProperty("os.arch")}, " +
            "Java ${System.getProperty("java.version")}, PostgreSQL ${postgresVersion()} in a container"
        val report = ProofReport(rounds, machine, System.getProperty("docket.proof.commit", "unknown"))
        Files.writeString(Files.createDirectories(root.resolve("build")).resolve("proof.md"), report.text())
        report.neverHappened().shouldBeEmpty()
    }
}
