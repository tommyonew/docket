package dev.docket.domain.money

private const val MAX_PENCE = 1_000_000_000L
private const val MILLION = 1_000_000L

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

/** Half a penny goes up. */
public operator fun Pence.times(rate: Rate): Pence {
    val millionths = Math.multiplyExact(value, rate.perMillion)
    return Pence(Math.addExact(millionths, MILLION / 2) / MILLION)
}

/**
 * One part for each weight, in the same order. The parts always add up to the whole.
 * Single pennies that are left over go to the largest remainders, and to the earlier part when two are equal.
 */
public fun Pence.splitBy(weights: List<Pence>): List<Pence> {
    val total = weights.sumOf { it.value }
    require(total > 0) { "a split needs a weight above 0" }

    // Each share times the total, so that the remainders stay whole numbers.
    val shares = weights.map { Math.multiplyExact(value, it.value) }
    val leftOver = value - shares.sumOf { it / total }
    // The sort keeps the order of equal remainders, so the earlier part comes first.
    val withExtraPenny = shares.indices.sortedByDescending { shares[it] % total }.take(leftOver.toInt()).toSet()
    return shares.mapIndexed { index, share -> Pence(share / total + if (index in withExtraPenny) 1 else 0) }
}
