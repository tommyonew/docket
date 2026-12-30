package dev.docket.office

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.net.BindException

class OfficeConfigurationTest {
    @Test
    fun `the office starts with a seed and a port`() {
        val configuration = OfficeConfiguration.from(listOf("-7", "9191"))
        configuration?.seed shouldBe -7
        configuration?.port shouldBe 9191
    }

    private fun start(vararg args: String) = checkNotNull(OfficeConfiguration.from(args.toList())).startOffice()

    @Test
    fun `the office that starts takes the port that was asked for`() {
        start("1", "0").use { first ->
            shouldThrow<BindException> { start("1", "${first.address.port}").close() }
        }
    }

    @Test
    fun `the office that starts has the faults of the seed`() {
        val failing = (1..200).map { "DK" + "$it".padStart(12, '0') }
            .filter { FaultPlan(7).ofSending(it, attempt = 1) == SendFault.Failure }
        failing.size shouldBeGreaterThan 3
        start("7", "0").use { office ->
            failing.map { Client(office).send(declaration(it)) } shouldBe failing.map { 500 }
        }
    }

    @Test
    fun `anything else is not understood`() {
        val wrong = listOf("", "7", "x 9191", "7 x", "7 -1", "7 65536", "7 9191 1").map { it.split(" ") }
        wrong.map { OfficeConfiguration.from(it) } shouldBe wrong.map { null }
    }
}
