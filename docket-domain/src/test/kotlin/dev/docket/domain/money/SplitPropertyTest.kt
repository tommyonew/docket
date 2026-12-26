package dev.docket.domain.money

import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** An invoice has 1 to 99 lines of at least 1 penny, and all lines together stay within the limit. */
class SplitPropertyTest {
    private val wholes = Arb.long(0L..1_000_000_000L).map(::Pence)
    private val invoices = Arb.list(Arb.long(1L..10_000_000L).map(::Pence), 1..99)
    private val invoicesWithEqualLines = Arb.list(Arb.long(1L..3L).map(::Pence), 2..20)

    @Test
    fun `the parts always add up to the whole`() = runBlocking<Unit> {
        checkAll(wholes, invoices) { whole, weights ->
            whole.splitBy(weights).sumOf { it.value } shouldBe whole.value
        }
    }

    /** The share is whole * weight / total. Both sides are multiplied by the total, so nothing is rounded here. */
    @Test
    fun `no part differs from its exact share by a full penny`() = runBlocking<Unit> {
        checkAll(wholes, invoices) { whole, weights ->
            val total = weights.sumOf { it.value }
            val parts = whole.splitBy(weights)
            parts.size shouldBe weights.size
            parts.zip(weights).forEach { (part, weight) ->
                abs(part.value * total - whole.value * weight.value) shouldBeLessThan total
            }
        }
    }

    @Test
    fun `the order of equal lines decides who gets the extra penny`() = runBlocking<Unit> {
        checkAll(wholes, invoicesWithEqualLines) { whole, weights ->
            val parts = whole.splitBy(weights)
            parts.size shouldBe weights.size
            parts.zip(weights).groupBy({ it.second }, { it.first.value }).values.forEach { equalLines ->
                equalLines.zipWithNext { earlier, later -> earlier shouldBeGreaterThanOrEqual later }
            }
        }
    }
}
