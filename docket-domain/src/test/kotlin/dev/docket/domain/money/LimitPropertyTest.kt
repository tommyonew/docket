package dev.docket.domain.money

import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.math.BigInteger

private const val LIMIT = 1_000_000_000L

/** The expected values are computed with [BigInteger], which has no limit of its own. */
class LimitPropertyTest {
    private val amounts = Arb.long(0L..LIMIT).map(::Pence)
    private val rates = Arb.choice(Arb.long(0L..3_000_000L), Arb.long(0L..Long.MAX_VALUE)).map(::Rate)

    @Test
    fun `a sum is null exactly when it passes the limit`() = runBlocking<Unit> {
        Pence(LIMIT - 1).plusOrNull(Pence(1)) shouldBe Pence(LIMIT)
        Pence(LIMIT).plusOrNull(Pence(1)) shouldBe null
        checkAll(amounts, amounts) { one, other ->
            one.plusOrNull(other)?.value shouldBe (one.value + other.value).takeIf { it <= LIMIT }
        }
    }

    @Test
    fun `a product is null exactly when it passes the limit`() = runBlocking<Unit> {
        checkAll(amounts, rates) { amount, rate ->
            val millionths = amount.value.toBigInteger() * rate.perMillion.toBigInteger()
            val rounded = (millionths + 500_000.toBigInteger()) / 1_000_000.toBigInteger()
            val expected = rounded.takeIf { it <= LIMIT.toBigInteger() }
            amount.timesOrNull(rate)?.value?.toBigInteger() shouldBe expected
        }
    }

    /** 1,000,000,000.499999 pence still round to the limit, and 1,000,000,000.5 do not. */
    @Test
    fun `the rounding decides at the limit`() {
        Pence(1).timesOrNull(Rate(1_000_000_000_499_999)) shouldBe Pence(LIMIT)
        Pence(1).timesOrNull(Rate(1_000_000_000_500_000)) shouldBe null
        Pence(0).timesOrNull(Rate(Long.MAX_VALUE)) shouldBe Pence(0)
    }
}
