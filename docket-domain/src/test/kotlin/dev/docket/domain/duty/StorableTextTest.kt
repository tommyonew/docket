package dev.docket.domain.duty

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class StorableTextTest {
    @Test
    fun `a character that cannot be stored is replaced, and nothing else changes`() {
        "a\u0000b".storable() shouldBe "a\uFFFDb"
        "half \uD83D pair".storable() shouldBe "half \uFFFD pair"
        "\uDE00 other half".storable() shouldBe "\uFFFD other half"
        "two halves \uDE00\uD83D".storable() shouldBe "two halves \uFFFD\uFFFD"
        "whole \uD83D\uDE00, é, \n and \u0001".storable() shouldBe "whole \uD83D\uDE00, é, \n and \u0001"
        listOf("a\u0000b", "\uDE00\uD83D").all { it.storable().canBeStored() } shouldBe true
    }
}
