package dev.docket.domain.declaration

private const val ID_DIGITS = 12
private const val MAX_ID = 999_999_999_999
private val MRN = Regex("[A-Z0-9]{18}")

/** From 1 to 999_999_999_999, because the LRN has room for 12 digits. */
@JvmInline
public value class DeclarationId(public val value: Long) {
    init {
        require(value in 1..MAX_ID) { "a declaration id is between 1 and $MAX_ID, not $value" }
    }
}

/**
 * The local reference number, for example DK000000000123. It is made from the id of the declaration and from nothing
 * else, so a second try to file cannot get a second number.
 */
@JvmInline
public value class Lrn(public val declaration: DeclarationId) {
    public val text: String get() = "DK" + declaration.value.toString().padStart(ID_DIGITS, '0')
}

/** The movement reference number that the office gives: 18 capital letters or digits, for example 26GB00000000000009. */
@JvmInline
public value class Mrn(public val text: String) {
    init {
        require(MRN.matches(text)) { "an MRN has 18 capital letters or digits, not '$text'" }
    }
}
