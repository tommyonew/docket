package dev.docket.service.store

import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.Reason
import dev.docket.domain.duty.Step
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.TariffSource
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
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
        val line = LineAssessment(
            line = 1,
            code = TUBES,
            customsValue = Pence(840_000),
            duty = Pence(50_400),
            vatValue = Pence(900_000),
            vat = Pence(180_000),
            steps = listOf(Step("Value", Pence(800_000), "from the invoice")),
            reliefsNotClaimed = listOf("measure 117"),
            source = TariffSource("invented/7612100000", DAY.minusDays(1), "abc"),
        )
        val stored = """{"on":"2026-12-27","lines":[{"line":1,"code":"7612100000","customsValuePence":840000,
            "dutyPence":50400,"vatValuePence":900000,"vatPence":180000,
            "steps":[{"label":"Value","amountPence":800000,"because":"from the invoice"}],
            "reliefsNotClaimed":["measure 117"],
            "source":{"url":"invented/7612100000","fetchedOn":"2026-12-26","sha256":"abc"}}]}"""
        val assessment = Assessment(DAY, listOf(line))
        Json.encodeToJsonElement(AssessmentJson.serializer(), assessment.toJson()) shouldBe
            Json.parseToJsonElement(stored)
        Json.decodeFromString<AssessmentJson>(stored).toAssessment() shouldBe assessment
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
