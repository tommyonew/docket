package dev.docket.domain.money

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MoneyTest {
    @Test
    fun `adds two amounts`() {
        Pence(840_000) + Pence(50_400) shouldBe Pence(890_400)
    }

    @Test
    fun `refuses a negative amount`() {
        shouldNotThrowAny { Pence(0) }
        shouldThrow<IllegalArgumentException> { Pence(-1) }
    }

    @Test
    fun `refuses more than 10 million pounds`() {
        shouldNotThrowAny { Pence(1_000_000_000) }
        shouldThrow<IllegalArgumentException> { Pence(1_000_000_001) }
    }

    @Test
    fun `refuses a sum of more than 10 million pounds`() {
        shouldThrow<IllegalArgumentException> { Pence(1_000_000_000) + Pence(1) }
    }

    @Test
    fun `rounds half a penny up`() {
        Pence(825) * Rate(60_000) shouldBe Pence(50)
    }

    @Test
    fun `rounds less than half a penny down`() {
        Pence(824) * Rate(60_000) shouldBe Pence(49)
    }

    @Test
    fun `refuses a negative rate`() {
        shouldNotThrowAny { Rate(0) }
        shouldThrow<IllegalArgumentException> { Rate(-1) }
    }

    @Test
    fun `refuses a product that is too large for a Long`() {
        shouldThrow<ArithmeticException> { Pence(1_000_000_000) * Rate(18_446_744_074) }
    }

    @Test
    fun `the split gives 14, 29 and 57`() {
        Pence(100).splitBy(listOf(Pence(1), Pence(2), Pence(4))) shouldBe listOf(Pence(14), Pence(29), Pence(57))
    }

    @Test
    fun `the split gives 334, 333 and 333`() {
        val equal = Pence(5_000)
        Pence(1_000).splitBy(listOf(equal, equal, equal)) shouldBe listOf(Pence(334), Pence(333), Pence(333))
    }

    @Test
    fun `splits the largest amount`() {
        val weights = listOf(Pence(999_999_999), Pence(1))
        Pence(1_000_000_000).splitBy(weights) shouldBe listOf(Pence(999_999_999), Pence(1))
    }

    @Test
    fun `a weight of 0 gets nothing`() {
        val weights = listOf(Pence(0), Pence(1), Pence(1), Pence(1))
        Pence(100).splitBy(weights) shouldBe listOf(Pence(0), Pence(34), Pence(33), Pence(33))
    }

    @Test
    fun `refuses a split without a weight`() {
        shouldThrow<IllegalArgumentException> { Pence(100).splitBy(emptyList()) }
        shouldThrow<IllegalArgumentException> { Pence(100).splitBy(listOf(Pence(0), Pence(0))) }
    }
}
