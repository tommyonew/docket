package dev.docket.service.store

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.service.office.AT
import dev.docket.service.office.NoticeId
import dev.docket.service.office.newNotice
import dev.docket.service.office.noticeJson
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** TX-6 and TX-7 of SPEC.md 4.2. */
class NoticeStoreIT : SendOrderIT() {
    private val notices =
        NoticeStore(NoticeRows(jdbc), DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, clock)

    private fun collect(vararg json: String) = notices.collect(json.map(::newNotice))

    private fun apply(id: String): ApplyResult = notices.apply(NoticeId(id))

    /** Each stored notice with its status and the reason of a conflict. */
    private fun stored(): Map<String, Pair<String, String?>> =
        jdbc.sql("SELECT notice_id, status, why FROM notice ORDER BY seq")
            .query { row, _ -> row.text("notice_id") to (row.text("status") to row.textOrNull("why")) }
            .list().toMap()

    private fun state(lrn: Lrn) = store.find(lrn.declaration)

    private fun conflict(json: String): String {
        collect(json)
        return apply(newNotice(json).id.text).shouldBeInstanceOf<ApplyResult.Conflict>().why
    }

    @Test
    fun `a page is stored with the number of its last notice, and nothing is applied yet`() {
        val lrn = filed()
        val before = state(lrn)
        notices.cursor() shouldBe 0
        collect(noticeJson(4, "ACCEPTED"), noticeJson(5, "RELEASED"))
        notices.cursor() shouldBe 5
        stored() shouldBe mapOf("n-4" to ("WAITING" to null), "n-5" to ("WAITING" to null))
        state(lrn) shouldBe before
        jdbc.sql("SELECT DISTINCT received_at FROM notice").query { row, _ -> row.timeOrNull("received_at") }
            .single() shouldBe NOW
    }

    @Test
    fun `a copy is stored once, and its number counts`() {
        collect(noticeJson(1, "ACCEPTED"))
        collect(noticeJson(2, "ACCEPTED", id = "n-1"), noticeJson(3, "ACCEPTED", id = "n-1"))
        stored().keys shouldBe setOf("n-1")
        notices.cursor() shouldBe 3
    }

    @Test
    fun `a known id changes nothing in the notice that is stored, whatever comes with it`() {
        fun rows() = jdbc.sql("SELECT seq, notice_id, lrn, body::text, status, why, received_at FROM notice ORDER BY 1")
            .query()
            .listOfRows()
        filed()
        collect(noticeJson(1, "ACCEPTED"), noticeJson(2, "RELEASED"))
        apply("n-1").shouldBeInstanceOf<ApplyResult.Moved>()
        val before = rows()
        passes(Duration.ofHours(1))
        collect(noticeJson(3, "REFUSED", id = "n-1"), noticeJson(4, "REFUSED", "DK000000000002", id = "n-2"))
        rows() shouldBe before
        notices.cursor() shouldBe 4
    }

    @Test
    fun `the highest number of a page counts, also when it is not the last one`() {
        collect(noticeJson(5, "ACCEPTED"), noticeJson(4, "RELEASED"))
        notices.cursor() shouldBe 5
    }

    @Test
    fun `a reader that was slower does not move the number back`() {
        collect(noticeJson(7, "ACCEPTED"))
        collect(noticeJson(3, "RELEASED"))
        notices.cursor() shouldBe 7
        notices.collect(emptyList())
        notices.cursor() shouldBe 7
    }

    @Test
    fun `a page that fails at its commit leaves nothing behind, so it is fetched again`() {
        plantError("CONSTRAINT TRIGGER planted AFTER UPDATE ON notice_cursor DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { collect(noticeJson(1, "ACCEPTED")) }
        stored() shouldBe emptyMap()
        notices.cursor() shouldBe 0
    }

    @Test
    fun `the notices that wait come by declaration, each in its order`() {
        collect(
            noticeJson(1, "ACCEPTED", lrn = "DK000000000002"),
            noticeJson(2, "RELEASED"),
            noticeJson(3, "ACCEPTED"),
            noticeJson(4, "RELEASED", lrn = "DK000000000002"),
        )
        conflict(noticeJson(5, "ACCEPTED"))
        notices.waiting().map { ids -> ids.map { it.text } } shouldBe listOf(listOf("n-1", "n-4"), listOf("n-2", "n-3"))
    }

    @Test
    fun `accepted and released move the declaration, and the history names the office`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"), noticeJson(2, "RELEASED"))
        passes(Duration.ofHours(1))
        apply("n-1").shouldBeInstanceOf<ApplyResult.Moved>().declaration shouldBe state(lrn)
        val accepted = state(lrn).shouldBeInstanceOf<Accepted>()
        accepted.mrn shouldBe MRN
        accepted.acceptedAt shouldBe Instant.parse(AT)
        passes(Duration.ofHours(1))
        apply("n-2").shouldBeInstanceOf<ApplyResult.Moved>()
        state(lrn).shouldBeInstanceOf<Released>().releasedAt shouldBe Instant.parse(AT)
        history(lrn.declaration).drop(4) shouldBe listOf(
            Change(5, "ACCEPTED", "office", NOW.plusSeconds(3600)),
            Change(6, "RELEASED", "office", NOW.plusSeconds(7200)),
        )
        stored().values.map { it.first } shouldBe listOf("APPLIED", "APPLIED")
    }

    @Test
    fun `refused keeps the words of the office`() {
        val lrn = filed()
        collect(noticeJson(1, "REFUSED"))
        apply("n-1")
        state(lrn).shouldBeInstanceOf<Refused>().problems shouldBe PROBLEMS
    }

    @Test
    fun `released before accepted waits, and goes on after it`() {
        val lrn = filed()
        collect(noticeJson(1, "RELEASED"), noticeJson(2, "ACCEPTED"))
        apply("n-1") shouldBe ApplyResult.TooEarly
        stored().getValue("n-1") shouldBe ("WAITING" to null)
        history(lrn.declaration).size shouldBe 4
        apply("n-2").shouldBeInstanceOf<ApplyResult.Moved>()
        apply("n-1").shouldBeInstanceOf<ApplyResult.Moved>()
        state(lrn).shouldBeInstanceOf<Released>()
    }

    @Test
    fun `the same news under another id changes nothing`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"), noticeJson(2, "ACCEPTED"))
        apply("n-1")
        apply("n-2") shouldBe ApplyResult.Repeated
        stored().getValue("n-2") shouldBe ("REPEATED" to null)
        history(lrn.declaration).size shouldBe 5
    }

    @Test
    fun `a notice about a declaration that Docket did not file is a conflict`() {
        val ready = ready()
        val unknown = listOf("DK000000000999", "DK000000000001", "", "dk000000000001", "x".repeat(40))
        unknown.forEachIndexed { index, lrn ->
            val why = conflict(noticeJson(index + 1L, "ACCEPTED", lrn))
            withClue(lrn) { why shouldBe "nothing was filed with its LRN" }
        }
        version(ready) shouldBe 3
    }

    @Test
    fun `a notice that cannot be read is a conflict, and the ones after it go on`() {
        val lrn = filed()
        conflict(noticeJson(1, "LOST")) shouldBe "it cannot be read"
        // Nobody knows what it says, so it does not prove that the office has the declaration.
        order(lrn).status shouldBe "WAITING"
        collect(noticeJson(2, "ACCEPTED"))
        apply("n-2").shouldBeInstanceOf<ApplyResult.Moved>()
        state(lrn).shouldBeInstanceOf<Accepted>()
    }

    @Test
    fun `an MRN that another declaration has is a conflict`() {
        filed("r-1")
        val second = filed("r-2")
        collect(noticeJson(1, "ACCEPTED"))
        apply("n-1")
        conflict(noticeJson(2, "ACCEPTED", lrn = second.text)) shouldBe
            "another declaration has the MRN 26GB00000000000009"
        history(second.declaration).size shouldBe 4
    }

    @Test
    fun `a conflict says why, and changes nothing in the declaration`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"))
        apply("n-1")
        val before = state(lrn)
        val why = conflict(noticeJson(2, "REFUSED"))
        stored().getValue("n-2") shouldBe ("CONFLICT" to why)
        state(lrn) shouldBe before
        history(lrn.declaration).size shouldBe 5
    }

    @Test
    fun `every notice about a filed declaration proves that the office has it`() {
        listOf("ACCEPTED", "REFUSED", "RELEASED").forEachIndexed { index, kind ->
            val lrn = filed("r-$index")
            val claimed = orders.claim(4).single()
            val mrn = "26GB0000000000000$index".takeIf { kind != "REFUSED" }
            collect(noticeJson(index + 1L, kind, lrn.text, mrn = mrn))
            apply("n-${index + 1}")
            val settled = OrderRow("RECEIVED", NOW, 0, NOW, leasedUntil = null, lastProblem = null)
            withClue(kind) { order(lrn) shouldBe settled }
            // The worker comes back with its result a moment later.
            orders.finish(claimed, TryResult.TryLater("planted"))
            order(lrn).status shouldBe "RECEIVED"
        }
    }

    @Test
    fun `an order that a person has is settled by a notice, and by a conflict too`() {
        listOf("r-1" to "ACCEPTED", "r-2" to "ACCEPTED").forEachIndexed { index, (request, kind) ->
            val lrn = filed(request)
            orders.finish(orders.claim(4).single(), TryResult.ForPerson("a person must look"))
            order(lrn).status shouldBe "WITH_PERSON"
            // The second one names the MRN of the first, so it is a conflict.
            collect(noticeJson(index + 1L, kind, lrn.text))
            apply("n-${index + 1}")
            order(lrn).status shouldBe "RECEIVED"
            order(lrn).lastProblem shouldBe null
        }
        stored().values.map { it.first } shouldBe listOf("APPLIED", "CONFLICT")
    }

    @Test
    fun `a notice that fails at its commit leaves everything as it was, and works later`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"))
        val before = state(lrn)
        plantError("CONSTRAINT TRIGGER planted AFTER INSERT ON history DEFERRABLE INITIALLY DEFERRED")
        failsAsPlanted { apply("n-1") }
        state(lrn) shouldBe before
        order(lrn).status shouldBe "WAITING"
        stored().getValue("n-1").first shouldBe "WAITING"
        removePlantedError()
        apply("n-1").shouldBeInstanceOf<ApplyResult.Moved>()
    }

    @Test
    fun `a notice is applied once, and an unknown id is an error of the program`() {
        filed()
        collect(noticeJson(1, "ACCEPTED"))
        apply("n-1").shouldBeInstanceOf<ApplyResult.Moved>()
        apply("n-1") shouldBe ApplyResult.DoneBefore
        shouldThrow<IllegalStateException> { apply("n-2") }
        version(DeclarationId(1)) shouldBe 5
    }
}
