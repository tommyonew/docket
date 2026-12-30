package dev.docket.office

import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class OfficeConfigurationTest {
    @Test
    fun `the office starts with a seed and a port`() {
        val configuration = OfficeConfiguration.from(listOf("-7", "9191"))
        configuration?.seed shouldBe -7
        configuration?.port shouldBe 9191
    }

    @Test
    fun `the office that starts has the faults of the seed`() {
        val failing = (1..200).map { "DK" + "$it".padStart(12, '0') }
            .filter { FaultPlan(7).ofSending(it, attempt = 1) == SendFault.Failure }
        failing.size shouldBeGreaterThan 3
        checkNotNull(OfficeConfiguration.from(listOf("7", "0"))).startOffice().use { office ->
            failing.map { Client(office).send(declaration(it)) } shouldBe failing.map { 500 }
        }
    }

    @Test
    fun `anything else is not understood`() {
        val wrong = listOf("", "7", "x 9191", "7 x", "7 -1", "7 65536", "7 9191 1").map { it.split(" ") }
        wrong.map { OfficeConfiguration.from(it) } shouldBe wrong.map { null }
    }
}
