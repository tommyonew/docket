package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.duty.Reason
import dev.docket.domain.tariff.DocumentCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test

/** The JSON is typed in, because stored rows have it. When one of these tests fails, old rows need a migration. */
class StoredJsonTest {
    @Test
    fun `an invoice has this JSON, and comes back equal`() {
        val stored = """{"reference":"INV-7","lines":[
            {"line":1,"description":"aluminium tubes","valuePence":800000,"origin":"US"},
            {"line":2,"description":"coated garments","valuePence":200000,"origin":"US"}],
            "transportToBorderPence":50000,"costsAfterBorderPence":12000}"""
        Json.encodeToJsonElement(InvoiceJson.serializer(), INVOICE.toJson()) shouldBe Json.parseToJsonElement(stored)
        Json.decodeFromString<InvoiceJson>(stored).toInvoice() shouldBe INVOICE
    }

    @Test
    fun `an approval has this JSON, and comes back equal`() {
        val stored = """{"code":"7612100000","documents":["Y053"],"approvedBy":"Alex Example"}"""
        Json.encodeToString(APPROVE_TUBES.toJson()) shouldBe stored
        Json.decodeFromString<ApprovalJson>(stored).toApproval() shouldBe APPROVE_TUBES
    }

    @Test
    fun `an assessment has this JSON, and comes back equal`() {
        val assessment = EachState(DeclarationId(1)).ready.assessment
        val garments = """{"line":2,"code":"6113009000","customsValuePence":210000,"dutyPence":25200,
            "vatValuePence":237600,"vatPence":47520,"reliefsNotClaimed":[],
            "source":{"url":"invented/6113009000","fetchedOn":"2026-12-26","sha256":"abc"}}"""
        val json = assessment.toJson()
        json.on shouldBe "2026-12-27"
        json.lines.map { it.reliefsNotClaimed } shouldBe listOf(listOf("measure 117"), emptyList())
        json.lines.last().steps.first() shouldBe StepJson("Value", 200_000, "from the invoice")
        val line = Json.encodeToJsonElement(LineAssessmentJson.serializer(), json.lines.last()).jsonObject
        line - "steps" shouldBe Json.parseToJsonElement(garments)
        Json.decodeFromString<AssessmentJson>(Json.encodeToString(json)).toAssessment() shouldBe assessment
    }

    @Test
    fun `every kind of reason has this JSON, and comes back equal`() {
        val stored = listOf(
            Reason.CodeNotFound(1) to """{"type":"CODE_NOT_FOUND","line":1}""",
            Reason.NotDeclarable(2) to """{"type":"NOT_DECLARABLE","line":2}""",
            Reason.NoSingleBaseDuty(3, 2) to """{"type":"NO_SINGLE_BASE_DUTY","line":3,"found":2}""",
            Reason.NoSingleVat(4, 0) to """{"type":"NO_SINGLE_VAT","line":4,"found":0}""",
            Reason.DutyNotInPercent(5, "5 GBP / kg") to
                """{"type":"DUTY_NOT_IN_PERCENT","line":5,"text":"5 GBP / kg"}""",
            Reason.DocumentMissing(6, "measure 724", setOf(Y053, DocumentCode("C085"))) to
                """{"type":"DOCUMENT_MISSING","line":6,"measure":"measure 724","oneOf":["Y053","C085"]}""",
            Reason.AmountTooLarge(7, "VAT value") to """{"type":"AMOUNT_TOO_LARGE","line":7,"label":"VAT value"}""",
            Reason.AmountTooLarge(null, "Total") to """{"type":"AMOUNT_TOO_LARGE","line":null,"label":"Total"}""",
            Reason.UnknownMeasure(8, "552", "measure 552") to
                """{"type":"UNKNOWN_MEASURE","line":8,"typeId":"552","description":"measure 552"}""",
        )
        stored.forEach { (reason, json) ->
            Json.encodeToString(reason.toJson()) shouldBe json
            Json.decodeFromString<ReasonJson>(json).toReason() shouldBe reason
        }
    }

    @Test
    fun `JSON with an unknown reason or a missing value is refused`() {
        listOf("""{"type":"BAD_WEATHER","line":1}""", """{"type":"NO_SINGLE_VAT","line":1}""").forEach { json ->
            shouldThrow<IllegalArgumentException> { Json.decodeFromString<ReasonJson>(json) }
        }
    }
}
