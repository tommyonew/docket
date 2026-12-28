package dev.docket.service.grpc

import com.google.protobuf.util.JsonFormat
import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.EachState
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test

private val printer = JsonFormat.printer().preservingProtoFieldNames()

/** The amounts of SPEC.md 3.4. The JSON of protobuf writes every 64-bit number as a text. */
private const val AMOUNTS =
    """{ "duty_pence": "75600", "vat_pence": "227520", "total_pence": "303120", "assessed_on": "2026-12-27" }"""
private const val FILED =
    """{ "lrn": "DK000000000123", "filed_at": "2026-12-27T10:00:00Z", "amounts": $AMOUNTS }"""
private const val MRN = "26GB00000000000009"

/** What is the same in every state, so the rest is the message of the state. */
private val COMMON = setOf("declaration_id", "invoice", "decisions")

class RepliesTest {
    private val states = EachState(DeclarationId(123))

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun reply(declaration: Declaration): JsonObject = json(printer.print(declaration.toReply())).jsonObject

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
    fun `every reply has the invoice as it was sent, and the decisions by line`() {
        val reply = states.filing.toReply()
        reply.declarationId shouldBe 123
        reply.invoice shouldBe SENT_INVOICE
        reply.decisionsMap shouldBe mapOf(1 to approveTubes(123).decision, 2 to approveGarments(123).decision)
        states.halfApproved.toReply().decisionsMap.keys shouldBe setOf(2)
    }
}
