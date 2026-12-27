package dev.docket.domain.declaration

/** From 1 to 999_999_999_999, because the LRN has room for 12 digits. */
@JvmInline
public value class DeclarationId(public val value: Long)

/**
 * The local reference number, for example DK000000000123. It is made from the id of the declaration and from nothing
 * else, so a second try to file cannot get a second number.
 */
@JvmInline
public value class Lrn(public val declaration: DeclarationId) {
    public val text: String get() = TODO()
}

/** The movement reference number that the office gives: 18 capital letters or digits, for example 26GB00000000000009. */
@JvmInline
public value class Mrn(public val text: String)
