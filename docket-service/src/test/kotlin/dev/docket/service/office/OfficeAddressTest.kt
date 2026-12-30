package dev.docket.service.office

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import org.junit.jupiter.api.Test
import java.net.URI

class OfficeAddressTest {
    @Test
    fun `an office on this computer is fine`() {
        shouldNotThrowAny { OfficeAddress(URI("http://127.0.0.1:9191")) }
    }

    @Test
    fun `an office anywhere else is refused, so nothing can go to a real authority`() {
        val elsewhere = listOf(
            "http://customs.example:9191",
            "http://10.0.0.1:9191",
            "http://0.0.0.0:9191",
            "http://localhost:9191",
            "http://127.0.0.1.customs.example:9191",
            "http://127.0.0.1:9191@customs.example:9191",
            "http://user@127.0.0.1:9191",
            "https://127.0.0.1:9191",
            "//127.0.0.1:9191",
            "127.0.0.1",
            "",
        )
        elsewhere.forEach { withClue(it) { shouldThrow<IllegalArgumentException> { OfficeAddress(URI(it)) } } }
    }

    @Test
    fun `an address without a usable port, or with more than a port, is refused`() {
        val unusable = listOf("", ":0", ":65536", ":9191/", ":9191/api", ":9191?a=b", ":9191#a")
        unusable.forEach {
            withClue(it) { shouldThrow<IllegalArgumentException> { OfficeAddress(URI("http://127.0.0.1$it")) } }
        }
    }
}
