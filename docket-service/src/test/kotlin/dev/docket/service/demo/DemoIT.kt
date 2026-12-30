package dev.docket.service.demo

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

/** So that `make demo` does not break without anybody noticing. */
class DemoIT {
    @Test
    fun `the story of the demo ends with a release and one entry in the books`() {
        val told = CopyOnWriteArrayList<String>()
        // Without settings for the log, because they would stay for every test after this one.
        val end = runBlocking { playDemo("demo_test", settings = emptyList()) { told += it } }
        end.released.mrn shouldBe "26GB00000000000001"
        val text = told.joinToString("\n")
        text shouldContain "line 1: Import control of fluorinated greenhouse gases"
        text shouldContain "Now there is a total: £3,031.20 of duty and VAT."
        text shouldContain "office  | DK000000000001: B2, the answer is lost"
        text shouldContain "service | send order DK000000000001 is now RECEIVED\n7. The clock of the office"
        text shouldContain "Warning: the tariff may have changed since it was fetched on 2026-12-26"
        text shouldContain "exactly one entry"
    }
}
