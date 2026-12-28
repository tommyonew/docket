package dev.docket.service.office

import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.EachState
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.jupiter.api.Test

/** The example of SPEC.md 5.2, for the declaration in the invented data. */
internal fun officeMessage(lrn: String): JsonElement = Json.parseToJsonElement(
    """
    { "lrn": "$lrn", "reference": "INV-7", "dutyPence": 75600, "vatPence": 227520,
      "lines": [
        { "line": 1, "code": "7612100000", "origin": "US", "documents": ["Y053"],
          "customsValuePence": 840000, "dutyPence": 50400, "vatPence": 180000 },
        { "line": 2, "code": "6113009000", "origin": "US", "documents": [],
          "customsValuePence": 210000, "dutyPence": 25200, "vatPence": 47520 } ] }
    """,
)

class DeclarationMessageTest {
    @Test
    fun `the office gets exactly this`() {
        val message = EachState(DeclarationId(123)).filing.toMessage()
        Json.encodeToJsonElement(DeclarationMessage.serializer(), message) shouldBe officeMessage("DK000000000123")
    }
}
