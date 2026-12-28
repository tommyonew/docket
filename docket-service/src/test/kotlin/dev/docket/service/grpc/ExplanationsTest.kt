package dev.docket.service.grpc

import dev.docket.api.v1.ExplainReply.ExplanationCase
import dev.docket.api.v1.ExplainedLine
import dev.docket.api.v1.Reason.Kind
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Reason
import dev.docket.domain.tariff.DocumentCode
import dev.docket.service.store.EachState
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Every reason with its message. A new one must come here too, or the last test fails. */
private val REASONS: Map<Reason, Pair<Kind, String>> = mapOf(
    Reason.CodeNotFound(1) to
        (Kind.CODE_NOT_FOUND to "There is no tariff file for this code."),
    Reason.NotDeclarable(2) to
        (Kind.NOT_DECLARABLE to "This is a heading, which is a group of codes. A declaration needs one of its codes."),
    Reason.NoSingleBaseDuty(3, found = 2) to
        (Kind.NO_SINGLE_BASE_DUTY to "2 base duties count for this origin and day, but it must be exactly one."),
    Reason.NoSingleVat(4, found = 0) to
        (Kind.NO_SINGLE_VAT to "0 standard VAT rates count for this origin and day, but it must be exactly one."),
    Reason.DutyNotInPercent(5, "92.00 GBP / 100 kg") to
        (Kind.DUTY_NOT_IN_PERCENT to "The duty is 92.00 GBP / 100 kg. Only a percentage can be calculated."),
    Reason.DocumentMissing(6, "Import control", setOf(DocumentCode("Y956"), DocumentCode("9066"))) to
        (Kind.DOCUMENT_MISSING to "Import control: name one of the documents 9066, Y956. Each is a legal statement."),
    Reason.UnknownMeasure(7, "109", "Supplementary unit") to
        (Kind.UNKNOWN_MEASURE to "Supplementary unit (type 109) counts for these goods, and there is no rule for it."),
    Reason.AmountTooLarge(null, "Total") to
        (Kind.AMOUNT_TOO_LARGE to "Total: more than £10,000,000.00."),
)

class ExplanationsTest {
    private val states = EachState(DeclarationId(123))

    private fun ExplainedLine.steps(): List<Triple<String, Long, String>> =
        stepsList.map { Triple(it.label, it.amountPence, it.because) }

    @Test
    fun `the explanation names every step of every line, in the order of the calculation`() {
        val reply = states.ready.toExplanation()
        reply.declarationId shouldBe 123
        reply.explained.amounts shouldBe states.ready.toReply().ready.amounts
        reply.explained.linesList.map { it.number to it.code } shouldBe listOf(1 to "7612100000", 2 to "6113009000")
        reply.explained.linesList.map { it.steps() } shouldBe states.ready.assessment.lines.map { line ->
            line.steps.map { Triple(it.label, it.amount.value, it.because) }
        }
        val tubes = reply.explained.getLines(0)
        tubes.steps().first() shouldBe Triple("Value", 800_000L, "from the invoice")
        tubes.steps().map { it.second } shouldBe listOf(800_000L, 40_000, 840_000, 50_400, 9_600, 900_000, 180_000)
        tubes.reliefsNotClaimedList shouldBe listOf("measure 117")
        tubes.tariffUrl shouldBe "invented/7612100000"
        tubes.tariffFetchedOn shouldBe "2026-12-26"
    }

    @Test
    fun `after filing the explanation is still the one of the filed amounts`() {
        listOf(states.filing, states.accepted, states.released, states.refused).forEach {
            it.toExplanation() shouldBe states.ready.toExplanation()
        }
    }

    @Test
    fun `without an amount the explanation says what a person must do first`() {
        states.draft.toExplanation().codesMissing.linesList shouldBe listOf(1, 2)
        states.halfApproved.toExplanation().codesMissing.linesList shouldBe listOf(1)
        val unclear = states.needsBroker.toExplanation()
        unclear.explanationCase shouldBe ExplanationCase.UNCLEAR
        unclear.unclear.reasonsList shouldBe states.needsBroker.toReply().needsBroker.reasonsList
    }

    @Test
    fun `every reason has its kind, its line and its text`() {
        REASONS.forEach { (reason, expected) ->
            val message = reason.toMessage()
            (message.kind to message.text) shouldBe expected
            (if (message.hasLine()) message.line else null) shouldBe reason.line
        }
        val named = REASONS.values.map { it.first }
        named shouldNotContain Kind.KIND_UNSPECIFIED
        named.toSet() shouldBe Kind.entries.toSet() - Kind.KIND_UNSPECIFIED - Kind.UNRECOGNIZED
    }
}
