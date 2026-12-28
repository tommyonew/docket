package dev.docket.service.grpc

import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.api.v1.copy
import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.Change
import dev.docket.service.store.DAY
import dev.docket.service.store.GARMENTS
import dev.docket.service.store.StoreIT
import io.grpc.Status.Code
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/**
 * The reply table of SPEC.md 5.1. Three of its rows have a class of their own: INVALID_ARGUMENT is in [WrongRequestIT],
 * UNAVAILABLE in [UnreachableDatabaseTest] and INTERNAL in [UnexpectedErrorsIT].
 */
class ReplyTableIT : StoreIT() {
    private val service = ServedInProcess(store)
    private val first = DeclarationId(1)

    @AfterEach
    fun stop() = service.close()

    /** In version 3, with the total of the invented tariff. */
    private fun readyReply(): DeclarationReply {
        service.call { createDeclaration(CREATE) }
        service.call { approveLine(approveTubes(1)) }
        return service.call { approveLine(approveGarments(1)) }
    }

    @Test
    fun `OK - a new declaration is a draft with the invoice, and the history has the name of the person`() {
        val reply = service.call { createDeclaration(CREATE) }
        reply.declarationId shouldBe 1
        reply.stateCase shouldBe StateCase.DRAFT
        reply.invoice shouldBe SENT_INVOICE
        history(first) shouldBe listOf(Change(1, "DRAFT", "Alex Example", clock.time))
    }

    @Test
    fun `OK - the same request again gives the declaration as it is now`() {
        service.call { createDeclaration(CREATE) }
        val approved = service.call { approveLine(approveTubes(1)) }
        service.call { createDeclaration(CREATE) } shouldBe approved
        count("declaration") shouldBe 1
    }

    @Test
    fun `OK - approving and filing go from the invoice to the office with the names of the people`() {
        val ready = readyReply()
        ready.ready.amounts.totalPence shouldBe 303_120
        ready.decisionsMap shouldBe mapOf(1 to approveTubes(1).decision, 2 to approveGarments(1).decision)
        val filing = service.call { fileDeclaration(file(1)) }
        filing.filing.filed.lrn shouldBe "DK000000000001"
        service.call { getDeclaration(get(1)) } shouldBe filing
        history(first).map { it.actor } shouldBe listOf("Alex Example", "Alex Example", "Kim Sample", "Kim Sample")
        count("send_order") shouldBe 1
    }

    @Test
    fun `OK - filing twice with the same total files once, also when the second time is a day later`() {
        readyReply()
        val filing = service.call { fileDeclaration(file(1)) }
        service.call { fileDeclaration(file(1)) } shouldBe filing
        clock.time += Duration.ofDays(1)
        service.call { fileDeclaration(file(1)) } shouldBe filing
        count("send_order") shouldBe 1
    }

    @Test
    fun `OK - the explanation is the one of the declaration as it is now, with every step of every line`() {
        service.call { createDeclaration(CREATE) }
        service.call { explainDeclaration(get(1)) }.codesMissing.linesList shouldBe listOf(1, 2)
        service.call { approveLine(approveTubes(1)) }
        val ready = service.call { approveLine(approveGarments(1)) }.ready
        val explanation = service.call { explainDeclaration(get(1)) }
        explanation.declarationId shouldBe 1
        explanation.explained.amounts shouldBe ready.amounts
        explanation.explained.linesList.map { line -> line.stepsList.map { it.amountPence } } shouldBe listOf(
            listOf<Long>(800_000, 40_000, 840_000, 50_400, 9_600, 900_000, 180_000),
            listOf<Long>(200_000, 10_000, 210_000, 25_200, 2_400, 237_600, 47_520),
        )
    }

    @Test
    fun `NOT_FOUND - the declaration or the line does not exist`() {
        service.refused(Code.NOT_FOUND) { getDeclaration(get(99)) } shouldContain "declaration 99"
        service.refused(Code.NOT_FOUND) { explainDeclaration(get(99)) } shouldContain "declaration 99"
        service.refused(Code.NOT_FOUND) { approveLine(approveTubes(99)) } shouldContain "declaration 99"
        service.refused(Code.NOT_FOUND) { fileDeclaration(file(99)) } shouldContain "declaration 99"
        service.call { createDeclaration(CREATE) }
        service.refused(Code.NOT_FOUND) { approveLine(approveTubes(1).copy { line = 3 }) } shouldContain "no line 3"
    }

    @Test
    fun `ALREADY_EXISTS - the request id was used with another invoice`() {
        service.call { createDeclaration(CREATE) }
        val other = CREATE.copy { invoice = invoice.copy { costsAfterBorderPence = 12_001 } }
        service.refused(Code.ALREADY_EXISTS) { createDeclaration(other) } shouldContain "another invoice"
        count("declaration") shouldBe 1
    }

    @Test
    fun `FAILED_PRECONDITION - the state does not allow it`() {
        service.call { createDeclaration(CREATE) }
        service.refused(Code.FAILED_PRECONDITION) { fileDeclaration(file(1)) } shouldContain "DRAFT"
        service.call { approveLine(approveTubes(1).copy { decision = decision.copy { documents.clear() } }) }
        service.call { approveLine(approveGarments(1)) }.stateCase shouldBe StateCase.NEEDS_BROKER
        service.refused(Code.FAILED_PRECONDITION) { fileDeclaration(file(1)) } shouldContain "NEEDS_BROKER"
        count("send_order") shouldBe 0
        service.call { approveLine(approveTubes(1)) }
        service.call { fileDeclaration(file(1)) }
        service.refused(Code.FAILED_PRECONDITION) { approveLine(approveTubes(1)) } shouldContain "already filed"
    }

    @Test
    fun `FAILED_PRECONDITION - another total files nothing, and the answer has both`() {
        val ready = readyReply()
        val text = service.refused(Code.FAILED_PRECONDITION) { fileDeclaration(file(1, total = 303_119)) }
        text shouldContain "303120 pence and not 303119"
        service.call { getDeclaration(get(1)) } shouldBe ready
        count("send_order") shouldBe 0
    }

    @Test
    fun `FAILED_PRECONDITION - another total for a filed declaration does not sound as if nothing was filed`() {
        readyReply()
        val filing = service.call { fileDeclaration(file(1)) }
        val text = service.refused(Code.FAILED_PRECONDITION) { fileDeclaration(file(1, total = 303_119)) }
        text shouldContain "already filed with a total of 303120 pence and not 303119"
        text shouldNotContain "Nothing was filed"
        service.call { getDeclaration(get(1)) } shouldBe filing
        count("send_order") shouldBe 1
    }

    @Test
    fun `FAILED_PRECONDITION - an assessment of an earlier day files nothing until a line is approved again`() {
        val ready = readyReply()
        clock.time += Duration.ofDays(1)
        val text = service.refused(Code.FAILED_PRECONDITION) { fileDeclaration(file(1)) }
        text shouldContain "assessed on 2026-12-27, and today is 2026-12-28"
        service.call { getDeclaration(get(1)) } shouldBe ready
        count("send_order") shouldBe 0
        service.call { approveLine(approveTubes(1)) }.ready.amounts.assessedOn shouldBe "2026-12-28"
        service.call { fileDeclaration(file(1)) }.stateCase shouldBe StateCase.FILING
    }

    @Test
    fun `FAILED_PRECONDITION - a tariff file of a later day than today gives no amount, and nothing is stored`() {
        service.call { createDeclaration(CREATE) }
        val draft = service.call { approveLine(approveGarments(1)) }
        clock.time = Instant.parse("2026-12-25T23:59:59Z")
        val text = service.refused(Code.FAILED_PRECONDITION) { approveLine(approveTubes(1)) }
        text shouldContain "no assessment for 2026-12-25"
        text shouldContain "The tariff file of 7612100000 was fetched on 2026-12-26"
        text shouldContain "Nothing was stored"
        service.call { getDeclaration(get(1)) } shouldBe draft
        version(first) shouldBe 2
        clock.time = Instant.parse("2026-12-26T00:00:00Z")
        service.call { approveLine(approveTubes(1)) }.ready.amounts.assessedOn shouldBe "2026-12-26"
    }

    @Test
    fun `FAILED_PRECONDITION - one tariff file of a later day is enough, also when a person must decide first`() {
        service.call { createDeclaration(CREATE) }
        service.call { approveLine(approveGarments(1)) }
        fetchedOn[GARMENTS] = DAY.plusDays(1)
        val unclear = approveTubes(1).copy { decision = decision.copy { documents.clear() } }
        listOf(approveTubes(1), unclear).forEach { request ->
            service.refused(Code.FAILED_PRECONDITION) { approveLine(request) } shouldContain
                "The tariff file of 6113009000 was fetched on 2026-12-28"
        }
        version(first) shouldBe 2
        count("history") shouldBe 2
    }

    @Test
    fun `OK - a draft uses no tariff file yet, so one of a later day stops only the approval that would use it`() {
        service.call { createDeclaration(CREATE) }
        fetchedOn[GARMENTS] = DAY.plusDays(1)
        service.call { approveLine(approveGarments(1)) }.stateCase shouldBe StateCase.DRAFT
        version(first) shouldBe 2
        service.refused(Code.FAILED_PRECONDITION) { approveLine(approveTubes(1)) } shouldContain "6113009000"
        version(first) shouldBe 2
    }

    @Test
    fun `ABORTED - someone changed the declaration at the same time`() {
        readyReply()
        whileAssessing = {
            whileAssessing = {}
            elsewhere { service.call { approveLine(approveGarments(1)) } }
        }
        service.refused(Code.ABORTED) { approveLine(approveTubes(1)) } shouldContain "Read it again"
        clock.whenRead = {
            clock.whenRead = {}
            elsewhere { service.call { approveLine(approveGarments(1)) } }
        }
        service.refused(Code.ABORTED) { fileDeclaration(file(1)) } shouldContain "Read it again"
        withClue("only the two faster approvals are stored") { version(first) shouldBe 5 }
        count("send_order") shouldBe 0
    }
}
