package dev.docket.service.office

import dev.docket.domain.declaration.Mrn
import dev.docket.domain.filing.Notice
import dev.docket.service.store.MRN
import dev.docket.service.store.NOW
import dev.docket.service.store.PROBLEMS
import dev.docket.service.store.TestClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import java.net.URI
import java.time.Duration
import java.time.Instant

private val LRN = lrn(1)
private val CANNOT_BE_READ = NoticesResult.Unclear("the office sent something that is no list of new notices")

class NoticePageTest {
    private fun client(url: String) = OfficeClient(OfficeAddress(URI(url)), Duration.ofSeconds(5))

    /** Without the quotes around it. */
    private fun String.toJsonText(): String = JsonPrimitive(this).toString().removeSurrounding("\"")

    private fun read(json: String): Notice? = readNotice(newNotice(json).body, LRN)

    @Test
    fun `the notices of the fake office arrive, and only those after the number`() {
        val clock = TestClock(NOW)
        InventedOffice(clock).use { office ->
            val client = client(office.url)
            runBlocking { client.noticesAfter(0) } shouldBe NoticesResult.Page(emptyList())
            runBlocking { client.send(body(1)) }
            clock.time = NOW.plusSeconds(120)
            val page = runBlocking { client.noticesAfter(0) }.shouldBeInstanceOf<NoticesResult.Page>().notices
            page.map { it.seq to it.lrn } shouldBe listOf(1L to LRN.text, 2L to LRN.text)
            page.map { readNotice(it.body, LRN) } shouldBe listOf(
                Notice.AcceptedNotice(LRN, NOW.plusSeconds(10), Mrn("26GB00000000000001")),
                Notice.ReleasedNotice(LRN, NOW.plusSeconds(60), Mrn("26GB00000000000001")),
            )
            runBlocking { client.noticesAfter(1) } shouldBe NoticesResult.Page(page.drop(1))
        }
    }

    @Test
    fun `an office that does not answer with a page is unclear`() {
        FixedOffice(toQuestion = 500, toSending = 500).use { office ->
            runBlocking { client(office.url).noticesAfter(0) } shouldBe
                NoticesResult.Unclear("the office answered 500")
        }
        FixedOffice(toQuestion = 200, toSending = 500).use { office ->
            runBlocking { client(office.url).noticesAfter(0) } shouldBe CANNOT_BE_READ
        }
        HangingOffice("HTTP/1.1 200 OK\r\nContent-Length: 9\r\n\r\n[").use { office ->
            val impatient = OfficeClient(OfficeAddress(URI(office.url)), Duration.ofSeconds(1))
            runBlocking { impatient.noticesAfter(0) } shouldBe NoticesResult.Unclear("no answer within 1 s")
        }
    }

    @Test
    fun `without a number or an id a page cannot be stored, and an old number would never end`() {
        val right = noticeJson(seq = 8, kind = "ACCEPTED")
        readPage("[$right]", after = 7).shouldNotBeNull().single().seq shouldBe 8
        val wrong = listOf("", "{}", "[7]", "[{}]", "[$right", "[${right.replace("8", "null")}]") +
            listOf(noticeJson(7, "ACCEPTED"), noticeJson(8, "ACCEPTED", id = ""), noticeJson(8, "ACCEPTED", id = "a b"))
                .map { "[$right, $it]" } +
            "[${noticeJson(8, "ACCEPTED", id = "x".repeat(41))}]" +
            "[${right.replace("\"n-8\"", "null")}]" +
            "[${right.replace("\"noticeId\": \"n-8\",", "")}]"
        wrong.forEach { page -> withClue(page) { readPage(page, after = 7) shouldBe null } }
    }

    @Test
    fun `each kind has its values, and the time is cut to what the database keeps`() {
        val at = Instant.parse(AT)
        read(noticeJson(1, "ACCEPTED")) shouldBe Notice.AcceptedNotice(LRN, at, MRN)
        read(noticeJson(1, "REFUSED")) shouldBe Notice.RefusedNotice(LRN, at, PROBLEMS)
        read(noticeJson(1, "RELEASED")) shouldBe Notice.ReleasedNotice(LRN, at, MRN)
        read(noticeJson(1, "ACCEPTED").replace(AT, "2026-12-28T03:00:00.123456789Z"))?.at shouldBe
            Instant.parse("2026-12-28T03:00:00.123456Z")
        read(noticeJson(1, "ACCEPTED").replace("{", "{ \"new\": 1,")) shouldBe Notice.AcceptedNotice(LRN, at, MRN)
    }

    @Test
    fun `a notice that makes no sense is still one of the page, so it can be shown to a person`() {
        val right = noticeJson(1, "ACCEPTED")
        listOf(
            noticeJson(1, "LOST"),
            noticeJson(1, "ACCEPTED", mrn = null),
            noticeJson(1, "RELEASED", mrn = "26gb"),
            right.replace(AT, "yesterday"),
            right.replace(AT, "+300000-01-01T00:00:00Z"),
            right.replace(AT, "-5000-01-01T00:00:00Z"),
            right.replace("\"problems\": []", "\"problems\": 1e999999"),
            right.replace("\"lrn\": \"DK000000000001\",", ""),
        ).forEach { json -> withClue(json) { read(json) shouldBe null } }
    }

    @Test
    fun `the text of a notice that makes no sense is kept, so a person can see what came`() {
        val json = """{"seq":1,"noticeId":"n-1","lrn":"DK000000000001","kind":"LOST ?"}"""
        val kept = newNotice(json.replace("?", "\\ud83d")).body.getValue("unreadable").jsonPrimitive.content
        kept shouldBe json.replace("?", "\uFFFD")
    }

    @Test
    fun `a notice with values inside values without an end does not stop the page`() {
        val deepLists = "[".repeat(50_000) + "]".repeat(50_000)
        val deepObjects = """{"a":""".repeat(50_000) + "1" + "}".repeat(50_000)
        listOf(deepLists, deepObjects).forEach { deep ->
            val first = """{ "seq": 1, "noticeId": "n-1", "kind": $deep }"""
            val page = readPage("[$first, ${noticeJson(2, "ACCEPTED")}]", after = 0)
            page.shouldNotBeNull().map { readNotice(it.body, LRN) != null } shouldBe listOf(false, true)
        }
    }

    @Test
    fun `brackets and quotes inside a text are no values, so nothing of it is cut`() {
        // One quote, because two of them could cancel each other out, and a backslash right before the end.
        val problem = "[{".repeat(50) + """ 8" \ """ + "[".repeat(50) + "\\"
        val json = PROBLEMS.fold(noticeJson(1, "REFUSED")) { json, old -> json.replace(old, problem.toJsonText()) }
        read(json).shouldBeInstanceOf<Notice.RefusedNotice>().problems shouldBe listOf(problem, problem)
    }

    @Test
    fun `the first and the last time that a notice can have`() {
        fun isRead(time: String) = read(noticeJson(1, "ACCEPTED").replace(AT, time)) != null
        listOf("2000-01-01T00:00:00Z", "9999-12-31T23:59:59Z").map(::isRead) shouldBe listOf(true, true)
        listOf("1999-12-31T23:59:59Z", "+10000-01-01T00:00:00Z").map(::isRead) shouldBe listOf(false, false)
    }

    @Test
    fun `characters that the database cannot keep are replaced`() {
        val notice = newNotice(noticeJson(1, "REFUSED").replace("weight", "\\u0000 \\ud83d"))
        val refused = readNotice(notice.body, LRN).shouldBeInstanceOf<Notice.RefusedNotice>()
        refused.problems shouldBe listOf("The importer is not known.", "Line 2 has no \uFFFD \uFFFD.")
        newNotice(noticeJson(1, "ACCEPTED", lrn = "\\u0000" + "x".repeat(40))).lrn shouldBe "\uFFFD" + "x".repeat(21)
    }

    @Test
    fun `every text of a notice is stored with such characters replaced, or the database would refuse the page`() {
        fun body(sign: String) = newNotice(
            """{ "seq": 1, "noticeId": "n-1", "lrn": "a$sign", "kind": "REFUSED", "mrn": "b$sign", "at": "c$sign",
                "problems": ["d$sign"] }""",
        ).body
        listOf("\\u0000", "\\ud83d").forEach { body(it) shouldBe body("\uFFFD") }
        body("").keys shouldBe setOf("lrn", "kind", "mrn", "at", "problems")
    }

    @Test
    fun `a notice id is visible text, because it goes into the log`() {
        NoticeId("n-9").text shouldBe "n-9"
        listOf("", "a\nb", "é").forEach { shouldThrow<IllegalArgumentException> { NoticeId(it) } }
    }
}
