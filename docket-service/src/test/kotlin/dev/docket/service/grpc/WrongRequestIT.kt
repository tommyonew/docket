package dev.docket.service.grpc

import dev.docket.api.v1.ApproveLineRequest
import dev.docket.api.v1.CreateDeclarationRequest
import dev.docket.api.v1.FileDeclarationRequest
import dev.docket.api.v1.Invoice
import dev.docket.api.v1.InvoiceKt
import dev.docket.api.v1.InvoiceLineKt
import dev.docket.api.v1.copy
import dev.docket.api.v1.getDeclarationRequest
import dev.docket.service.store.StoreIT
import io.grpc.Status.Code
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldHaveMaxLength
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

private fun withInvoice(change: InvoiceKt.Dsl.() -> Unit): CreateDeclarationRequest {
    val changed: Invoice = SENT_INVOICE.copy(change)
    return CREATE.copy { invoice = changed }
}

private fun withLine(change: InvoiceLineKt.Dsl.() -> Unit): CreateDeclarationRequest =
    withInvoice { lines[1] = lines[1].copy(change) }

/** Each request is right except for one value, and the text beside it must be in the answer. */
private val WRONG_CREATIONS: Map<String, CreateDeclarationRequest> = mapOf(
    "invoice is missing" to CREATE.copy { clearInvoice() },
    "transport_to_border_pence is missing" to withInvoice { clearTransportToBorderPence() },
    "costs_after_border_pence is missing" to withInvoice { clearCostsAfterBorderPence() },
    "transport_to_border_pence: -1 pence is not between" to withInvoice { transportToBorderPence = -1 },
    "costs_after_border_pence: -1 pence is not between" to withInvoice { costsAfterBorderPence = -1 },
    "number of the 2. line is missing" to withLine { clearNumber() },
    "value_pence of line 2 is missing" to withLine { clearValuePence() },
    "a request id has 1 to 64 characters" to CREATE.copy { clearRequestId() },
    "the name of the person needs 1 to 64 characters" to CREATE.copy { clearCreatedBy() },
    "the name of the person has a character that cannot be stored" to CREATE.copy { createdBy = "Alex\u0000" },
    "'office' is not the name of a person" to CREATE.copy { createdBy = "Office" },
    "the reference of the invoice needs 1 to 64 characters" to withInvoice { clearReference() },
    "an invoice has 1 to 99 lines" to withInvoice { lines.clear() },
    "not numbered from 1 in order" to withLine { number = 3 },
    "line 2 has no value" to withLine { valuePence = 0 },
    "value_pence of line 2: -1 pence is not between" to withLine { valuePence = -1 },
    "line 2 needs a text" to withLine { clearDescription() },
    "origin of line 2: an origin has two capital letters" to withLine { origin = "usa" },
)

private val WRONG_APPROVALS: Map<String, ApproveLineRequest> = mapOf(
    "declaration_id is missing" to approveTubes(1).copy { clearDeclarationId() },
    "line is missing" to approveTubes(1).copy { clearLine() },
    "decision is missing" to approveTubes(1).copy { clearDecision() },
    "a commodity code has 10 digits" to approveTubes(1).copy { decision = decision.copy { code = "7612" } },
    "a document code has 4" to approveTubes(1).copy { decision = decision.copy { documents += "y053" } },
    "the name of the person needs 1 to 64 characters" to
        approveTubes(1).copy { decision = decision.copy { approvedBy = " " } },
    "'office' is not the name of a person" to
        approveTubes(1).copy { decision = decision.copy { approvedBy = "office" } },
)

private val WRONG_FILINGS: Map<String, FileDeclarationRequest> = mapOf(
    "declaration_id is missing" to file(1).copy { clearDeclarationId() },
    "confirmed_total_pence is missing" to file(1).copy { clearConfirmedTotalPence() },
    "confirmed_total_pence: -5 pence is not between" to file(1).copy { confirmedTotalPence = -5 },
    "the name of the person needs 1 to 64 characters" to file(1).copy { clearFiledBy() },
    "'office' is not the name of a person" to file(1).copy { filedBy = "OFFICE" },
)

/** INVALID_ARGUMENT: a value breaks SPEC.md 3.1, or a number is missing. Trap T6: a missing one is not 0. */
class WrongRequestIT : StoreIT() {
    private val service = ServedInProcess(store)

    @AfterEach
    fun stop() = service.close()

    @Test
    fun `a wrong request for a new declaration names the value and stores nothing`() {
        WRONG_CREATIONS.forEach { (text, request) ->
            withClue(text) {
                service.refused(Code.INVALID_ARGUMENT) { createDeclaration(request) } shouldContain text
                count("declaration") shouldBe 0
            }
        }
        service.call { createDeclaration(CREATE) }
    }

    @Test
    fun `a wrong approval or filing names the value and changes nothing`() {
        ready()
        WRONG_APPROVALS.forEach { (text, request) ->
            withClue(text) { service.refused(Code.INVALID_ARGUMENT) { approveLine(request) } shouldContain text }
        }
        WRONG_FILINGS.forEach { (text, request) ->
            withClue(text) { service.refused(Code.INVALID_ARGUMENT) { fileDeclaration(request) } shouldContain text }
        }
        count("history") shouldBe 3
        count("send_order") shouldBe 0
        service.call { fileDeclaration(file(1)) }
    }

    @Test
    fun `a question without a declaration, or with an impossible one, is refused`() {
        val nothing = getDeclarationRequest {}
        service.refused(Code.INVALID_ARGUMENT) { getDeclaration(nothing) } shouldContain "declaration_id is missing"
        service.refused(Code.INVALID_ARGUMENT) { explainDeclaration(nothing) } shouldContain "declaration_id is missing"
        service.refused(Code.INVALID_ARGUMENT) { getDeclaration(get(0)) } shouldContain "a declaration id is between"
    }

    @Test
    fun `a very long value still gets its answer`() {
        val long = approveTubes(1).copy { decision = decision.copy { code = "7".repeat(100_000) } }
        val text = service.refused(Code.INVALID_ARGUMENT) { approveLine(long) }
        text shouldContain "a commodity code has 10 digits"
        text shouldHaveMaxLength 500
    }
}
