package dev.docket.domain.money

internal const val MAX_PENCE = 1_000_000_000L
private const val RATE_SCALE = 1_000_000L

/** The largest product of pence and rate that still rounds to the limit. */
private const val MAX_PRODUCT = MAX_PENCE * RATE_SCALE + RATE_SCALE / 2 - 1

/** Whole pence, from 0 to 1_000_000_000, which is 10 million pounds. */
@JvmInline
public value class Pence(public val value: Long) {
    init {
        require(value in 0..MAX_PENCE) { "$value pence is not between 0 and $MAX_PENCE" }
    }
}

/** Parts of a million, so 6 % is 60_000. */
@JvmInline
public value class Rate(public val perMillion: Long) {
    init {
        require(perMillion >= 0) { "a rate of $perMillion per million is negative" }
    }
}

public operator fun Pence.plus(other: Pence): Pence = Pence(Math.addExact(value, other.value))

/** Null when the sum passes the limit. */
internal fun Pence.plusOrNull(other: Pence): Pence? = if (other.value > MAX_PENCE - value) null else this + other

/** Null when the product passes the limit, however large the rate is. */
internal fun Pence.timesOrNull(rate: Rate): Pence? =
    if (value > 0 && rate.perMillion > MAX_PRODUCT / value) null else this * rate

/** Half a penny goes up. */
public operator fun Pence.times(rate: Rate): Pence {
    val millionths = Math.multiplyExact(value, rate.perMillion)
    return Pence(Math.addExact(millionths, RATE_SCALE / 2) / RATE_SCALE)
}

/**
 * One part for each weight, in the same order. The parts always add up to the whole.
 * Single pennies that are left over go to the largest remainders, and to the earlier part when two are equal.
 */
public fun Pence.splitBy(weights: List<Pence>): List<Pence> {
    val total = weights.sumOf { it.value }
    require(total > 0) { "a split needs a weight above 0" }

    // Each share is still multiplied by the total, so that the remainders are whole numbers.
    val scaledShares = weights.map { Math.multiplyExact(value, it.value) }
    val leftOver = value - scaledShares.sumOf { it / total }
    // The sort keeps the order of equal remainders, so the earlier part comes first.
    val byRemainder = scaledShares.indices.sortedByDescending { scaledShares[it] % total }
    val withExtraPenny = byRemainder.take(leftOver.toInt()).toSet()
    return scaledShares.mapIndexed { index, scaled -> Pence(scaled / total + if (index in withExtraPenny) 1 else 0) }
}
