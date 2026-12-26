package dev.docket.domain.money

/** Whole pence, from 0 to 1_000_000_000, which is 10 million pounds. */
@JvmInline
public value class Pence(public val value: Long)

/** Parts of a million, so 6 % is 60_000. */
@JvmInline
public value class Rate(public val perMillion: Long)

public operator fun Pence.plus(other: Pence): Pence = TODO("by hand")

/** Half a penny goes up. */
public operator fun Pence.times(rate: Rate): Pence = TODO("by hand")

/**
 * One part for each weight, in the same order. The parts always add up to the whole.
 * Single pennies that are left over go to the largest remainders, and to the earlier part when two are equal.
 */
public fun Pence.splitBy(weights: List<Pence>): List<Pence> = TODO("by hand")
