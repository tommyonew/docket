package dev.docket.domain.tariff

import dev.docket.domain.duty.info
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class TariffTest {
    @ParameterizedTest
    @ValueSource(strings = ["761210000", "76121000000", "761210000A", "７612100000", "7612100000\n", ""])
    fun `a commodity code has exactly 10 digits`(text: String) {
        shouldThrow<IllegalArgumentException> { CommodityCode(text) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["U", "USA", "us", "U1", "ÄÖ", ""])
    fun `an origin has two capital letters`(text: String) {
        shouldThrow<IllegalArgumentException> { Origin(text) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["Y05", "Y0533", "y053", "Y05-", ""])
    fun `a document code has four capital letters or digits`(text: String) {
        shouldThrow<IllegalArgumentException> { DocumentCode(text) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["Y053", "999L", "9001", "ABCD"])
    fun `a document code may mix letters and digits in any place`(text: String) {
        DocumentCode(text).text shouldBe text
    }

    @Test
    fun `a commodity code may start with a zero`() {
        CommodityCode("0207541000").digits shouldBe "0207541000"
    }

    @Test
    fun `an area covers its members only`() {
        val area = Area("2005", setOf(Origin("NO"), Origin("CH")), emptySet())
        area.covers(Origin("NO")) shouldBe true
        area.covers(Origin("US")) shouldBe false
    }

    @Test
    fun `an area does not cover a member that is excluded`() {
        Area("1011", setOf(Origin("NO"), Origin("US")), setOf(Origin("US"))).covers(Origin("US")) shouldBe false
    }

    @Test
    fun `refuses a condition group that accepts no document`() {
        shouldThrow<IllegalArgumentException> { ConditionGroup("B", emptySet()) }
    }

    @Test
    fun `refuses a control without a condition`() {
        shouldThrow<IllegalArgumentException> { Measure.Control(info("724"), emptyList()) }
    }
}
