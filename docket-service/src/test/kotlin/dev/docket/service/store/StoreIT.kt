package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Approval
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.AfterEach
import org.springframework.core.NestedRuntimeException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CompletableFuture

/** One row of `history`. */
internal data class Change(val version: Int, val state: String, val actor: String, val at: Instant?)

/** A clock that the test moves. Its zone is not UTC, so a day in the wrong zone shows. */
internal class TestClock(@Volatile var time: Instant) : Clock() {
    /** What happens while the store reads the time, which is after it has read the row. */
    var whenRead: () -> Unit = {}

    override fun instant(): Instant = time.also { whenRead() }

    override fun getZone(): ZoneId = ZoneOffset.ofHours(14)
    override fun withZone(zone: ZoneId): Clock = fixed(time, zone)
}

/** The store with everything real except the clock and the tariff. */
abstract class StoreIT : DatabaseIT() {
    internal val clock = TestClock(NOW)

    /** What happens while somebody looks into the tariff, which is after the row was read. */
    protected var whileAssessing: () -> Unit = {}

    /** The day on which the file of a code was fetched, when it is another one than in [TARIFF]. */
    internal val fetchedOn = mutableMapOf<CommodityCode, LocalDate>()

    private fun find(code: CommodityCode): TariffEntry? {
        val entry = TARIFF.find(code)
        val day = fetchedOn[code] ?: return entry
        return entry?.copy(source = entry.source.copy(fetchedOn = day))
    }

    protected val store = DeclarationStore(
        DeclarationRows(jdbc),
        SendOrderRows(jdbc),
        transactions,
        Tariff { code -> find(code).also { whileAssessing() } },
        clock,
    )

    protected fun created(request: String = "r-1"): DeclarationId =
        store.create(RequestId(request), INVOICE, ALEX).shouldBeInstanceOf<CreateResult.Created>().draft.id

    /** In version 3, after two approvals. */
    protected fun ready(request: String = "r-1"): DeclarationId = created(request).also { id ->
        approve(id, 1, APPROVE_TUBES)
        approve(id, 2, APPROVE_GARMENTS)
    }

    protected fun approve(id: DeclarationId, line: Int, approval: Approval) =
        store.approve(id, line, approval).shouldBeInstanceOf<ApproveResult.Approved>().declaration

    @AfterEach
    fun removePlantedError() {
        jdbc.sql("DROP FUNCTION IF EXISTS planted() CASCADE").update()
    }

    protected fun plantError(trigger: String) {
        jdbc.sql(
            "CREATE FUNCTION planted() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''planted''; END'",
        ).update()
        jdbc.sql("CREATE $trigger FOR EACH ROW EXECUTE FUNCTION planted()").update()
    }

    /** A failed statement and a failed commit are different exceptions of Spring. */
    protected fun failsAsPlanted(change: () -> Unit) {
        shouldThrow<NestedRuntimeException> { change() }.mostSpecificCause.message shouldContain "planted"
    }

    /** Another person at the same time, so with a connection and a transaction of their own. */
    protected fun <T> elsewhere(work: () -> T): T = CompletableFuture.supplyAsync(work).get()

    internal fun history(id: DeclarationId): List<Change> =
        jdbc.sql("SELECT version, state, actor, at FROM history WHERE declaration_id = :id ORDER BY version")
            .param("id", id.value)
            .query { row, _ ->
                Change(row.getInt("version"), row.text("state"), row.text("actor"), row.timeOrNull("at"))
            }
            .list()

    protected fun version(id: DeclarationId): Int =
        jdbc.sql("SELECT version FROM declaration WHERE id = :id").param("id", id.value).query(Int::class.java).single()
}
