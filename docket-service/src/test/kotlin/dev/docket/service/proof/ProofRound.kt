package dev.docket.service.proof

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Ready
import dev.docket.domain.tariff.Tariff
import dev.docket.service.office.OfficeAddress
import dev.docket.service.office.OfficeClient
import dev.docket.service.store.ALEX
import dev.docket.service.store.ApproveResult
import dev.docket.service.store.CreateResult
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.FileResult
import dev.docket.service.store.NoticeRows
import dev.docket.service.store.NoticeStore
import dev.docket.service.store.RequestId
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.SendOrderStore
import dev.docket.service.store.TestClock
import dev.docket.service.work.FilingWorker
import dev.docket.service.work.NoticeReader
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.support.TransactionOperations
import java.net.URI
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

private val START = Instant.parse("2026-12-28T08:00:00Z")
private val STOP = Duration.ofDays(3)

/** Real time for each slow request. The client refuses less. */
private val PATIENCE = Duration.ofSeconds(1)
private val LEASE = Duration.ofSeconds(30)

/** The notices of B8 come 6 hours late. */
private const val HOURS_AFTER = 7
private const val MOST_TICKS = 2_000
private const val DECLARATIONS = 200
private const val FILED_AT_ONCE = 20

/** One seed: the service with everything real but its clock, and the office with the faults of the seed. */
internal class ProofRound(
    private val seed: Long,
    private val isStopped: Boolean,
    private val jdbc: JdbcClient,
    transactions: TransactionOperations,
    tariff: Tariff,
) : AutoCloseable {
    private val random = Random(seed)
    private val clock = TestClock(START)
    val office = WatchedOffice(clock, seed)
    private val rows = DeclarationRows(jdbc)
    private val orderRows = SendOrderRows(jdbc)
    private val stopping = StoppingTransactions(transactions)
    private val store = DeclarationStore(rows, orderRows, stopping, tariff, clock)
    private val client = OfficeClient(OfficeAddress(URI(office.url)), PATIENCE)
    private val worker =
        FilingWorker(SendOrderStore(orderRows, transactions, clock, LEASE), client, clock, atOnce = 4)
    private val reader = NoticeReader(NoticeStore(NoticeRows(jdbc), rows, orderRows, transactions, clock), client)

    /** Runs until nothing is due any more. */
    fun run(): Evidence {
        val cases = InventedCases(random)
        (1..DECLARATIONS).chunked(FILED_AT_ONCE).forEach { numbers ->
            numbers.forEach { bring(it, cases.next(it)) }
            // Before a stop, everything is sent at one time, so that many answers are still missing.
            if (!isStopped) tick(Duration.ofSeconds(5))
        }
        if (isStopped) {
            tick(Duration.ZERO)
            office.books()
            clock.time += STOP
        }
        // Three minutes for the notices on time, then longer steps for the late ones.
        repeat(36) { tick(Duration.ofSeconds(5)) }
        finishOrders()
        repeat(HOURS_AFTER) { tick(Duration.ofHours(1)) }
        finishOrders()
        return EvidenceReader(jdbc, office).read()
    }

    private fun finishOrders() {
        repeat(MOST_TICKS) {
            if (waiting() == 0) return
            tick(Duration.ofSeconds(5))
        }
        error("seed $seed: ${waiting()} send orders still wait")
    }

    private fun waiting(): Int =
        jdbc.sql("SELECT count(*) FROM send_order WHERE status = 'WAITING'").query(Int::class.java).single()

    /** The two timers of the service, at the same time. */
    private fun tick(pause: Duration) {
        runBlocking {
            coroutineScope {
                launch { worker.sendDue() }
                launch { reader.readNew() }
            }
        }
        clock.time += pause
    }

    private fun bring(number: Int, case: Case) {
        val created = store.create(RequestId("proof-$number"), case.invoice, ALEX)
        val id = (created as CreateResult.Created).draft.id
        val last = case.approvals.map { (line, approval) -> store.approve(id, line, approval) }.last()
        val declaration = (last as ApproveResult.Approved).declaration
        if (declaration is Ready) file(id, declaration)
    }

    /** One filing in ten ends right after its commit. The caller hears nothing and files again. */
    private fun file(id: DeclarationId, ready: Ready) {
        fun file() = store.file(id, ready.assessment.total, ALEX)
        stopping.stopsAfterNextCommit = random.nextInt(10) == 0
        val result = try {
            file()
        } catch (_: ServiceStopped) {
            file()
        }
        val isFiled = result is FileResult.Filed || result is FileResult.FiledBefore
        check(isFiled) { "declaration ${id.value} was not filed" }
    }

    override fun close() = office.close()
}
