package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Ready
import dev.docket.domain.money.Pence
import dev.docket.service.office.DeclarationMessage
import dev.docket.service.office.toMessage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.core.NestedRuntimeException
import java.time.Duration
import java.time.Instant

private val ONE_DAY = Duration.ofDays(1)

class FileIT : StoreIT() {
    @AfterEach
    fun removePlantedErrors() {
        jdbc.sql("DROP FUNCTION IF EXISTS planted() CASCADE").update()
    }

    @Test
    fun `filing writes the declaration, the send order and the history together`() {
        val id = ready()
        clock.time = NOW.plusSeconds(60)
        val filing = store.file(id, TOTAL, Actor("Kim Sample")).shouldBeInstanceOf<FileResult.Filed>().filing
        filing.filedAt shouldBe NOW.plusSeconds(60)
        store.find(id) shouldBe filing
        history(id).last() shouldBe Change(4, "FILING", "Kim Sample", NOW.plusSeconds(60))
        val order = jdbc.sql("SELECT * FROM send_order").query { row, _ ->
            row.json<DeclarationMessage>("body") shouldBe filing.toMessage()
            row.timeOrNull("next_try_at") shouldBe NOW.plusSeconds(60)
            listOf("lrn", "status", "attempts", "first_sent_at", "leased_until", "last_problem").map(row::textOrNull)
        }
        order.single() shouldBe listOf(filing.lrn.text, "WAITING", "0", null, null, null)
    }

    @Test
    fun `filing writes the declaration, the send order and the history not at all when one of them fails`() {
        val id = ready()
        val before = store.find(id)
        val plants = listOf(
            "TRIGGER planted BEFORE UPDATE ON declaration",
            "TRIGGER planted BEFORE INSERT ON history",
            "TRIGGER planted BEFORE INSERT ON send_order",
            // This one fails only at the commit, when everything is written.
            "CONSTRAINT TRIGGER planted AFTER INSERT ON send_order DEFERRABLE INITIALLY DEFERRED",
        )
        plants.forEach { plant ->
            plantError(plant)
            withClue(plant) {
                val thrown = shouldThrow<NestedRuntimeException> { store.file(id, TOTAL, ALEX) }
                thrown.mostSpecificCause.message shouldContain "planted"
                store.find(id) shouldBe before
                history(id).map { it.version } shouldBe listOf(1, 2, 3)
                count("send_order") shouldBe 0
            }
            removePlantedErrors()
        }
        store.file(id, TOTAL, ALEX).shouldBeInstanceOf<FileResult.Filed>()
    }

    @Test
    fun `another total files nothing`() {
        val id = ready()
        store.file(id, Pence(303_119), ALEX) shouldBe FileResult.OtherTotal(TOTAL)
        nothingIsFiled(id)
    }

    @Test
    fun `an assessment of another day files nothing until a line is approved again`() {
        val id = ready()
        clock.time = Instant.parse("2026-12-28T00:00:00Z")
        store.file(id, TOTAL, ALEX) shouldBe FileResult.OtherDay(DAY, DAY.plusDays(1))
        nothingIsFiled(id)
        approve(id, 2, APPROVE_GARMENTS)
        store.file(id, TOTAL, ALEX).shouldBeInstanceOf<FileResult.Filed>()
    }

    @Test
    fun `a draft and a declaration that needs a broker are not filed`() {
        val id = created()
        store.file(id, TOTAL, ALEX) shouldBe FileResult.NotReady(EachState(id).draft)
        approve(id, 2, APPROVE_GARMENTS)
        val unclear = approve(id, 1, APPROVE_TUBES.copy(documents = emptySet()))
        store.file(id, TOTAL, ALEX) shouldBe FileResult.NotReady(unclear)
        store.file(DeclarationId(99), TOTAL, ALEX) shouldBe FileResult.NoDeclaration
        count("send_order") shouldBe 0
        version(id) shouldBe 3
    }

    @Test
    fun `filing twice with the same total files once, also when the second time is a day later`() {
        val id = ready()
        val filing = store.file(id, TOTAL, ALEX).shouldBeInstanceOf<FileResult.Filed>().filing
        store.file(id, TOTAL, ALEX) shouldBe FileResult.FiledBefore(filing)
        clock.time = NOW.plus(ONE_DAY)
        store.file(id, TOTAL, ALEX) shouldBe FileResult.FiledBefore(filing)
        store.file(id, Pence(1), ALEX) shouldBe FileResult.OtherTotal(TOTAL)
        store.find(id) shouldBe filing
        version(id) shouldBe 4
        count("send_order") shouldBe 1
    }

    @Test
    fun `an approval that is faster than the filing leaves nothing filed`() {
        val id = ready()
        clock.whenRead = {
            clock.whenRead = {}
            elsewhere { approve(id, 2, APPROVE_GARMENTS) }
        }
        store.file(id, TOTAL, ALEX) shouldBe FileResult.ChangedMeanwhile
        store.find(id).shouldBeInstanceOf<Ready>()
        history(id).map { it.state } shouldBe listOf("DRAFT", "DRAFT", "READY", "READY")
        count("send_order") shouldBe 0
    }

    @Test
    fun `a time is cut to microseconds, so a filed declaration comes back equal`() {
        val id = ready()
        clock.time = Instant.parse("2026-12-27T10:00:00.123456789Z")
        val filing = store.file(id, TOTAL, ALEX).shouldBeInstanceOf<FileResult.Filed>().filing
        filing.filedAt shouldBe Instant.parse("2026-12-27T10:00:00.123456Z")
        store.find(id).shouldBeInstanceOf<Filing>() shouldBe filing
    }

    private fun nothingIsFiled(id: DeclarationId) {
        store.find(id).shouldBeInstanceOf<Ready>()
        version(id) shouldBe 3
        count("send_order") shouldBe 0
    }

    private fun plantError(trigger: String) {
        jdbc.sql(
            "CREATE FUNCTION planted() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''planted''; END'",
        ).update()
        jdbc.sql("CREATE $trigger FOR EACH ROW EXECUTE FUNCTION planted()").update()
    }
}
