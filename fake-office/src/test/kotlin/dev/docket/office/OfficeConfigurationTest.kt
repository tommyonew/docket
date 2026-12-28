package dev.docket.office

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
    fun `anything else is not understood`() {
        val wrong = listOf("", "7", "x 9191", "7 x", "7 -1", "7 65536", "7 9191 1").map { it.split(" ") }
        wrong.map { OfficeConfiguration.from(it) } shouldBe wrong.map { null }
    }
}
