package dev.docket.service.store

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import org.junit.jupiter.api.Test

class IdentitiesTest {
    @Test
    fun `a request id has 1 to 64 letters, digits, hyphens and underscores`() {
        shouldNotThrowAny { RequestId("Shop_7-" + "x".repeat(57)) }
        listOf("", "x".repeat(65), "a b", "a.b", "é", "a\n").forEach { text ->
            shouldThrow<IllegalArgumentException> { RequestId(text) }
        }
    }

    @Test
    fun `the history needs a name with 1 to 64 characters, not only blanks`() {
        shouldNotThrowAny { Person("x".repeat(64)) }
        listOf("", " ", "x".repeat(65), "Alex\u0000", "Alex \uD83D", "office", "Office").forEach { name ->
            shouldThrow<IllegalArgumentException> { Person(name) }
        }
    }
}
