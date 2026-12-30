package dev.docket.office

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.time.Duration

class OfficeServerTest : OfficeTest() {
    @Test
    fun `a declaration is in the books as it was sent, with the time`() {
        client.send() shouldBe 202
        val entry = """{ "receivedAt": "2026-12-28T03:00:00Z", "declaration": ${declaration()} }"""
        Json.parseToJsonElement(client.get("/books").body) shouldBe Json.parseToJsonElement("[$entry]")
    }

    @Test
    fun `the office knows an LRN only when it has stored it`() {
        client.get("/declarations/DK000000000123").status shouldBe 404
        client.send()
        val known = client.get("/declarations/DK000000000123")
        known.status shouldBe 200
        Json.decodeFromString<Entry>(known.body) shouldBe client.books().single()
        client.get("/declarations/DK000000000124").status shouldBe 404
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
        unreadable.map { client.send(it) } shouldBe unreadable.map { 400 }
        client.books() shouldBe emptyList()
    }

    @Test
    fun `a body that is not UTF-8 is refused, and nothing is stored`() {
        val body = declaration().replace("INV-7", "INV-é")
        client.sendBytes(body.toByteArray(Charsets.ISO_8859_1)) shouldBe 400
        client.books() shouldBe emptyList()
        client.sendBytes(body.toByteArray(Charsets.UTF_8)) shouldBe 202
        client.books().single().declaration.reference shouldBe "INV-é"
    }

    @Test
    fun `a second declaration with the same LRN is refused for 48 hours and accepted after that`() {
        client.send() shouldBe 202
        clock.time = START + Duration.ofHours(47)
        client.send() shouldBe 409
        clock.time = START + Duration.ofHours(48).minusMillis(1)
        client.send() shouldBe 409
        client.books().size shouldBe 1
        clock.time = START + Duration.ofHours(49)
        client.send() shouldBe 202
        client.books().map { it.receivedAt } shouldBe listOf("2026-12-28T03:00:00Z", "2026-12-30T04:00:00Z")
        clock.time = START + Duration.ofHours(49 + 47)
        client.send() shouldBe 409
        // So the second copy can go another way than the first.
        faults.copies shouldBe listOf(1, 2)
    }

    @Test
    fun `exactly after 48 hours the LRN is free again`() {
        client.send() shouldBe 202
        clock.time = START + Duration.ofHours(48)
        client.send() shouldBe 202
    }

    @Test
    fun `the office answers with the last entry when it has stored an LRN twice`() {
        client.send()
        clock.time = START + Duration.ofHours(49)
        client.send(declaration().replace("INV-7", "INV-8"))
        val last = Json.decodeFromString<Entry>(client.get("/declarations/DK000000000123").body)
        "${last.receivedAt} ${last.declaration.reference}" shouldBe "2026-12-30T04:00:00Z INV-8"
    }

    @Test
    fun `another LRN is never refused`() {
        client.send(declaration("DK000000000001")) shouldBe 202
        client.send(declaration("DK000000000002")) shouldBe 202
        client.books().map { it.declaration.lrn } shouldBe listOf("DK000000000001", "DK000000000002")
    }

    @Test
    fun `a declaration is accepted after 10 seconds and released after a minute`() {
        client.send()
        clock.time = START + Duration.ofSeconds(9)
        client.notices() shouldBe emptyList()
        clock.time = START + Duration.ofSeconds(59)
        client.notices().map { it.kind } shouldBe listOf(NoticeKind.ACCEPTED)
        clock.time = START + Duration.ofSeconds(60)
        val mrn = "26GB00000000000001"
        client.notices() shouldBe listOf(
            Notice(1, "n-1", "DK000000000123", NoticeKind.ACCEPTED, mrn, "2026-12-28T03:00:10Z", emptyList()),
            Notice(2, "n-2", "DK000000000123", NoticeKind.RELEASED, mrn, "2026-12-28T03:01:00Z", emptyList()),
        )
    }

    @Test
    fun `a notice is written with the names of the spec`() {
        client.send(declaration("DK000000000001"))
        faults.course = Course(isRefused = true, fault = null)
        client.send(declaration("DK000000000002"))
        clock.time = START + Duration.ofMinutes(1)
        Json.parseToJsonElement(client.get("/notices?after=0").body) shouldBe Json.parseToJsonElement(
            """
            [ { "seq": 1, "noticeId": "n-1", "lrn": "DK000000000001", "kind": "ACCEPTED",
                "mrn": "26GB00000000000001", "at": "2026-12-28T03:00:10Z", "problems": [] },
              { "seq": 2, "noticeId": "n-3", "lrn": "DK000000000002", "kind": "REFUSED",
                "mrn": null, "at": "2026-12-28T03:00:10Z", "problems": ["The importer is not known."] },
              { "seq": 3, "noticeId": "n-2", "lrn": "DK000000000001", "kind": "RELEASED",
                "mrn": "26GB00000000000001", "at": "2026-12-28T03:01:00Z", "problems": [] } ]
            """,
        )
    }

    @Test
    fun `each declaration has an MRN of its own, with the year in which it was stored`() {
        client.send(declaration("DK000000000001"))
        clock.time = START + Duration.ofDays(4)
        client.send(declaration("DK000000000002"))
        clock.time = START + Duration.ofDays(5)
        client.notices().map { "${it.lrn.takeLast(1)} ${it.mrn}" } shouldBe
            listOf("1 26GB00000000000001", "1 26GB00000000000001", "2 27GB00000000000002", "2 27GB00000000000002")
    }

    @Test
    fun `a refused declaration has one notice with the problems and no MRN`() {
        faults.course = Course(isRefused = true, fault = null)
        client.send()
        clock.time = START + Duration.ofDays(1)
        val problems = listOf("The importer is not known.")
        client.notices() shouldBe
            listOf(Notice(1, "n-1", "DK000000000123", NoticeKind.REFUSED, null, "2026-12-28T03:00:10Z", problems))
        val sent = Json.parseToJsonElement(client.get("/notices?after=0").body).jsonArray.single().jsonObject
        sent["mrn"] shouldBe JsonNull
    }

    @Test
    fun `notices come in the order of their number, at most 100 at a time`() {
        val lrns = (1..60).map { "DK" + "$it".padStart(12, '0') }
        lrns.forEach { client.send(declaration(it)) }
        clock.time = START + Duration.ofMinutes(1)
        client.notices().map { it.seq } shouldBe (1L..100).toList()
        client.notices(after = 100).map { it.seq } shouldBe (101L..120).toList()
        client.notices(after = 120) shouldBe emptyList()
        (client.notices() + client.notices(after = 100)).map { it.lrn } shouldBe lrns + lrns
        (client.notices() + client.notices(after = 100)).map { it.noticeId }.toSet().size shouldBe 120
    }

    @Test
    fun `a jump of three days gives the same notices as three days of waiting`() {
        client.send(declaration("DK000000000001"))
        clock.time = START + Duration.ofSeconds(30)
        client.send(declaration("DK000000000002"))
        clock.time = START + Duration.ofDays(3)
        client.notices().map { "${it.lrn.takeLast(1)} ${it.kind} ${it.at}" } shouldBe listOf(
            "1 ACCEPTED 2026-12-28T03:00:10Z",
            "2 ACCEPTED 2026-12-28T03:00:40Z",
            "1 RELEASED 2026-12-28T03:01:00Z",
            "2 RELEASED 2026-12-28T03:01:30Z",
        )
    }

    @Test
    fun `a request that the office does not have is not found, and notices need a number`() {
        val unknown = listOf("/", "/declarations", "/declarationsX", "/books/1")
        unknown.map { client.get(it).status } shouldBe unknown.map { 404 }
        val withoutNumber = listOf("/notices", "/notices?after=", "/notices?after=x", "/notices?before=1")
        withoutNumber.map { client.get(it).status } shouldBe withoutNumber.map { 400 }
    }

    @Test
    fun `a question for notices with anything but after is refused`() {
        val others = listOf("hereafter=0", "limit=5&after=0", "after=0&limit=5", "0")
        others.map { client.get("/notices?$it").status } shouldBe others.map { 400 }
    }

    @Test
    fun `an error of the office itself is printed, so nobody takes it for a lost request`() {
        faults.isBroken = true
        val printed = ByteArrayOutputStream()
        val before = System.err
        System.setErr(PrintStream(printed, true))
        try {
            shouldThrow<IOException> { client.send() }
        } finally {
            System.setErr(before)
        }
        "$printed" shouldContain "a broken plan"
    }

    @Test
    fun `only this computer can reach the office`() {
        office.address.address.hostAddress shouldBe "127.0.0.1"
    }
}
