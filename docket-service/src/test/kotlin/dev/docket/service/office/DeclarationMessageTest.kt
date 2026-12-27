package dev.docket.service.office

import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.EachState
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class DeclarationMessageTest {
    @Test
    fun `the office gets exactly this`() {
        val message = EachState(DeclarationId(123)).filing.toMessage()
        Json.encodeToJsonElement(DeclarationMessage.serializer(), message) shouldBe Json.parseToJsonElement(
            """
            { "lrn": "DK000000000123", "reference": "INV-7", "dutyPence": 75600, "vatPence": 227520,
              "lines": [
                { "line": 1, "code": "7612100000", "origin": "US", "documents": ["Y053"],
                  "customsValuePence": 840000, "dutyPence": 50400, "vatPence": 180000 },
                { "line": 2, "code": "6113009000", "origin": "US", "documents": [],
                  "customsValuePence": 210000, "dutyPence": 25200, "vatPence": 47520 } ] }
            """,
        )
    }
}
