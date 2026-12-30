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
        val end = runBlocking { playDemo("demo_test") { told += it } }
        end.released.mrn shouldBe "26GB00000000000001"
        val text = told.joinToString("\n")
        text shouldContain "line 1: Import control of fluorinated greenhouse gases"
        text shouldContain "Now there is a total: £3,031.20 of duty and VAT."
        text shouldContain "office  | DK000000000001: B2, the answer is lost"
        text shouldContain "exactly one entry"
    }
}
