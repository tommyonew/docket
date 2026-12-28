package dev.docket.service.grpc

import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType
import com.google.protobuf.util.JsonFormat
import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.duty.Invoice
import dev.docket.domain.money.Pence
import dev.docket.service.store.APPROVE_TUBES
import dev.docket.service.store.DAY
import dev.docket.service.store.EachState
import dev.docket.service.store.INVOICE
import dev.docket.service.store.TARIFF
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import java.time.LocalDate

private val printer = JsonFormat.printer().preservingProtoFieldNames()

/** The amounts of SPEC.md 3.4. The JSON of protobuf writes every 64-bit number as a text. */
private const val AMOUNTS_OF_THE_DAY =
    """{ "duty_pence": "75600", "vat_pence": "227520", "total_pence": "303120", "assessed_on": "2026-12-27" }"""

/** The invented tariff was fetched a day before the assessment. */
private const val WARNING =
    "the tariff may have changed since it was fetched on 2026-12-26, so this answer can be wrong."
private const val AMOUNTS =
    """{ "duty_pence": "75600", "vat_pence": "227520", "total_pence": "303120", "assessed_on": "2026-12-27",
         "tariff_warning": "$WARNING" }"""
private const val FILED =
    """{ "lrn": "DK000000000123", "filed_at": "2026-12-27T10:00:00Z", "amounts": $AMOUNTS }"""
private const val MRN = "26GB00000000000009"

/** What is the same in every state, so the rest is the message of the state. */
private val COMMON = setOf("declaration_id", "invoice", "decisions")

private fun Descriptor.withNested(): List<Descriptor> =
    listOf(this) + nestedTypes.filterNot { it.options.mapEntry }.flatMap { it.withNested() }

class RepliesTest {
    private val states = EachState(DeclarationId(123))

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun reply(declaration: Declaration): JsonObject = json(printer.print(declaration.toReply())).jsonObject

    /** The amounts of the two lines, each with a tariff file that was fetched on its own day. */
    private fun amountsWithFilesOf(vararg fetchedOn: LocalDate): JsonElement {
        val lines = states.ready.assessment.lines.zip(fetchedOn) { line, day ->
            line.copy(source = line.source.copy(fetchedOn = day))
        }
        return json(printer.print(states.ready.assessment.copy(lines = lines).toAmounts()))
    }

    private fun stateOf(declaration: Declaration): JsonElement = JsonObject(reply(declaration) - COMMON)

    @Test
    fun `the reply has the message of its state and no other`() {
        stateOf(states.draft) shouldBe json("""{ "draft": {} }""")
        stateOf(states.halfApproved) shouldBe json("""{ "draft": {} }""")
        stateOf(states.ready) shouldBe json("""{ "ready": { "amounts": $AMOUNTS } }""")
        stateOf(states.filing) shouldBe json("""{ "filing": { "filed": $FILED } }""")
        stateOf(states.accepted) shouldBe json(
            """{ "accepted": { "filed": $FILED, "mrn": "$MRN", "accepted_at": "2026-12-27T10:01:00Z" } }""",
        )
        stateOf(states.released) shouldBe json(
            """
            { "released": { "filed": $FILED, "mrn": "$MRN", "accepted_at": "2026-12-27T10:01:00Z",
                            "released_at": "2026-12-27T10:02:00Z" } }
            """,
        )
        stateOf(states.refused) shouldBe json(
            """
            { "refused": { "filed": $FILED,
                           "problems": ["The importer is not known.", "Line 2 has no weight."] } }
            """,
        )
        states.all.map { it.toReply().stateCase }.toSet() shouldBe StateCase.entries.toSet() - StateCase.STATE_NOT_SET
    }

    @Test
    fun `a declaration that needs a broker says why, and which documents count`() {
        stateOf(states.needsBroker) shouldBe json(
            """
            { "needs_broker": { "reasons": [ { "line": 1, "kind": "DOCUMENT_MISSING",
              "text": "measure 724: name one of the documents Y053. Each is a legal statement." } ] } }
            """,
        )
    }

    @Test
    fun `an amount of 0 is written like any other`() {
        val tubes = INVOICE.lines.first().copy(value = Pence(1))
        val penny = Invoice("INV-8", listOf(tubes), transportToBorder = Pence(0), costsAfterBorder = Pence(0))
        val ready = newDraft(DeclarationId(123), penny).approve(1, APPROVE_TUBES, TARIFF, DAY)
        stateOf(ready) shouldBe json(
            """
            { "ready": { "amounts": { "duty_pence": "0", "vat_pence": "0", "total_pence": "0",
                                      "assessed_on": "2026-12-27", "tariff_warning": "$WARNING" } } }
            """,
        )
    }

    @Test
    fun `amounts from tariff files of the same day have no warning`() {
        amountsWithFilesOf(DAY, DAY) shouldBe json(AMOUNTS_OF_THE_DAY)
    }

    @Test
    fun `a tariff file that is newer than the assessment is no reason for the warning`() {
        amountsWithFilesOf(DAY.plusDays(1), DAY) shouldBe json(AMOUNTS_OF_THE_DAY)
        amountsWithFilesOf(DAY.plusDays(1), DAY.plusDays(1)) shouldBe json(AMOUNTS_OF_THE_DAY)
    }

    @Test
    fun `one older tariff file is enough for the warning, and it names the oldest`() {
        listOf(DAY.minusDays(3) to DAY, DAY to DAY.minusDays(3), DAY.minusDays(1) to DAY.minusDays(3)).forEach {
            amountsWithFilesOf(it.first, it.second) shouldBe json(AMOUNTS.replace("2026-12-26", "2026-12-24"))
        }
    }

    @Test
    fun `every number of the API shows when it is missing, so nobody reads that as 0`() {
        val numbers = DeclarationReply.getDescriptor().file.messageTypes.flatMap { it.withNested() }
            .flatMap { it.fields }
            .filter { !it.isRepeated && it.javaType in setOf(JavaType.INT, JavaType.LONG) }
        numbers.map { it.fullName } shouldContain "docket.v1.Step.amount_pence"
        numbers.filterNot { it.hasPresence() }.map { it.fullName } shouldBe emptyList()
    }

    @Test
    fun `every reply has the invoice as it was sent, and the decisions by line`() {
        val reply = states.filing.toReply()
        reply.declarationId shouldBe 123
        reply.invoice shouldBe SENT_INVOICE
        reply.decisionsMap shouldBe mapOf(1 to approveTubes(123).decision, 2 to approveGarments(123).decision)
        states.halfApproved.toReply().decisionsMap.keys shouldBe setOf(2)
    }
}
