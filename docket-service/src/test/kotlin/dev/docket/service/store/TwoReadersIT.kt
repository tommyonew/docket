package dev.docket.service.store

import dev.docket.domain.declaration.Lrn
import dev.docket.service.office.NoticeId
import dev.docket.service.office.newNotice
import dev.docket.service.office.noticeJson
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Two readers at the same time, as when an old service still runs while a new one starts. */
class TwoReadersIT : SendOrderIT() {
    private val notices =
        NoticeStore(NoticeRows(jdbc), DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, clock)

    private fun collect(vararg json: String) = notices.collect(json.map(::newNotice))

    private fun states(lrn: Lrn): List<String> = history(lrn.declaration).map { it.state }.drop(3)

    /** Applies [second] in a second reader that starts before the first one has stored [first]. */
    private fun applyTogether(first: String, second: String): ApplyResult {
        val result = transactions.execute {
            notices.apply(NoticeId(first)).shouldBeInstanceOf<ApplyResult.Moved>()
            val other = CompletableFuture.supplyAsync { notices.apply(NoticeId(second)) }
            // It either waits for a lock of the first one, or it is done, and then its result says that it went wrong.
            while (!other.isDone && waitingForLocks() == 0) Thread.onSpinWait()
            other
        }
        return result.get(20, TimeUnit.SECONDS)
    }

    private fun waitingForLocks(): Int =
        jdbc.sql("SELECT count(*) FROM pg_locks WHERE NOT granted").query(Int::class.java).single()

    @Test
    fun `the second reader of a notice waits, and then leaves it alone`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"))
        applyTogether("n-1", "n-1") shouldBe ApplyResult.DoneBefore
        jdbc.sql("SELECT status FROM notice").query(String::class.java).single() shouldBe "APPLIED"
        states(lrn) shouldBe listOf("FILING", "ACCEPTED")
    }

    @Test
    fun `the second notice of a declaration waits for the first one, and then follows it`() {
        val lrn = filed()
        collect(noticeJson(1, "ACCEPTED"), noticeJson(2, "RELEASED"))
        applyTogether("n-1", "n-2").shouldBeInstanceOf<ApplyResult.Moved>()
        states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED")
    }

    @Test
    fun `two readers with the same notices change each declaration once`() {
        val lrns = (1..4).map { filed("r-$it") }
        lrns.forEachIndexed { index, lrn ->
            val mrn = "26GB0000000000000$index"
            collect(noticeJson(10L + index, "ACCEPTED", lrn.text, mrn = mrn))
            collect(noticeJson(20L + index, "RELEASED", lrn.text, mrn = mrn))
        }
        val readers = List(4) {
            CompletableFuture.supplyAsync { repeat(2) { notices.waiting().flatten().forEach(notices::apply) } }
        }
        readers.forEach { it.get(20, TimeUnit.SECONDS) }
        lrns.forEach { lrn ->
            states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED")
        }
    }
}
