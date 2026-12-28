package dev.docket.office

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import java.time.Duration

class OfficeServerTest : OfficeTest() {
    @Test
    fun `a declaration is in the books as it was sent, with the time`() {
        send() shouldBe 202
        val entry = """{ "receivedAt": "2026-12-28T03:00:00Z", "declaration": ${declaration()} }"""
        Json.parseToJsonElement(get("/books").body) shouldBe Json.parseToJsonElement("[$entry]")
    }

    @Test
    fun `the office knows an LRN only when it has stored it`() {
        get("/declarations/DK000000000123").status shouldBe 404
        send()
        val known = get("/declarations/DK000000000123")
        known.status shouldBe 200
        Json.decodeFromString<Entry>(known.body) shouldBe books().single()
        get("/declarations/DK000000000124").status shouldBe 404
    }

    @Test
    fun `a body that cannot be read is refused, and nothing is stored`() {
        val unreadable = listOf(
            "",
            "no JSON",
            "[]",
            declaration().replace("\"vatPence\": 227520,", ""),
            declaration().replace("\"reference\"", "\"colour\": \"red\", \"reference\""),
            declaration().replace("75600", "\"much\""),
        )
        unreadable.map { send(it) } shouldBe unreadable.map { 400 }
        books() shouldBe emptyList()
    }

    @Test
    fun `a second declaration with the same LRN is refused for 48 hours and accepted after that`() {
        send() shouldBe 202
        clock.time = START + Duration.ofHours(47)
        send() shouldBe 409
        clock.time = START + Duration.ofHours(48).minusMillis(1)
        send() shouldBe 409
        books().size shouldBe 1
        clock.time = START + Duration.ofHours(49)
        send() shouldBe 202
        books().map { it.receivedAt } shouldBe listOf("2026-12-28T03:00:00Z", "2026-12-30T04:00:00Z")
        clock.time = START + Duration.ofHours(49 + 47)
        send() shouldBe 409
    }

    @Test
    fun `exactly after 48 hours the LRN is free again`() {
        send() shouldBe 202
        clock.time = START + Duration.ofHours(48)
        send() shouldBe 202
    }

    @Test
    fun `another LRN is never refused`() {
        send(declaration("DK000000000001")) shouldBe 202
        send(declaration("DK000000000002")) shouldBe 202
        books().map { it.declaration.lrn } shouldBe listOf("DK000000000001", "DK000000000002")
    }

    @Test
    fun `a declaration is accepted after 10 seconds and released after a minute`() {
        send()
        clock.time = START + Duration.ofSeconds(9)
        notices() shouldBe emptyList()
        clock.time = START + Duration.ofSeconds(59)
        notices().map { it.kind } shouldBe listOf(NoticeKind.ACCEPTED)
        clock.time = START + Duration.ofSeconds(60)
        val mrn = "26GB00000000000001"
        notices() shouldBe listOf(
            Notice(1, "n-1", "DK000000000123", NoticeKind.ACCEPTED, mrn, "2026-12-28T03:00:10Z", emptyList()),
            Notice(2, "n-2", "DK000000000123", NoticeKind.RELEASED, mrn, "2026-12-28T03:01:00Z", emptyList()),
        )
    }

    @Test
    fun `a refused declaration has one notice with the problems and no MRN`() {
        faults.course = Course(isRefused = true, fault = null)
        send()
        clock.time = START + Duration.ofDays(1)
        val problems = listOf("The importer is not known.")
        notices() shouldBe
            listOf(Notice(1, "n-1", "DK000000000123", NoticeKind.REFUSED, null, "2026-12-28T03:00:10Z", problems))
        val sent = Json.parseToJsonElement(get("/notices?after=0").body).jsonArray.single().jsonObject
        sent["mrn"] shouldBe JsonNull
    }

    @Test
    fun `notices come in the order of their number, at most 100 at a time`() {
        val lrns = (1..60).map { "DK" + "$it".padStart(12, '0') }
        lrns.forEach { send(declaration(it)) }
        clock.time = START + Duration.ofMinutes(1)
        notices().map { it.seq } shouldBe (1L..100).toList()
        notices(after = 100).map { it.seq } shouldBe (101L..120).toList()
        notices(after = 120) shouldBe emptyList()
        (notices() + notices(after = 100)).map { it.lrn } shouldBe lrns + lrns
        (notices() + notices(after = 100)).map { it.noticeId }.toSet().size shouldBe 120
    }

    @Test
    fun `a jump of three days gives the same notices as three days of waiting`() {
        send(declaration("DK000000000001"))
        clock.time = START + Duration.ofSeconds(30)
        send(declaration("DK000000000002"))
        clock.time = START + Duration.ofDays(3)
        notices().map { "${it.lrn.takeLast(1)} ${it.kind} ${it.at}" } shouldBe listOf(
            "1 ACCEPTED 2026-12-28T03:00:10Z",
            "2 ACCEPTED 2026-12-28T03:00:40Z",
            "1 RELEASED 2026-12-28T03:01:00Z",
            "2 RELEASED 2026-12-28T03:01:30Z",
        )
    }

    @Test
    fun `a request that the office does not have is not found, and notices need a number`() {
        listOf("/", "/declarations", "/declarationsX", "/books/1").map { get(it).status } shouldBe List(4) { 404 }
        listOf("/notices", "/notices?after=", "/notices?after=x", "/notices?before=1").map { get(it).status } shouldBe
            List(4) { 400 }
    }

    @Test
    fun `only this computer can reach the office`() {
        office.address.address.hostAddress shouldBe "127.0.0.1"
    }
}
