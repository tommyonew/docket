package dev.docket.service.store

import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.newDraft
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.Origin
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

private const val CALLERS = 6

/** Each one differs from the stored invoice in one place only, so no part of it can be left out of the comparison. */
private val OTHER_INVOICES = INVOICE.lines.let { (tubes, garments) ->
    listOf(
        INVOICE.copy(reference = "INV-8"),
        INVOICE.copy(transportToBorder = Pence(50_001)),
        INVOICE.copy(costsAfterBorder = Pence(12_001)),
        INVOICE.copy(lines = listOf(tubes)),
        INVOICE.copy(lines = listOf(tubes, garments.copy(value = Pence(200_001)))),
        INVOICE.copy(lines = listOf(tubes, garments.copy(description = "coated coats"))),
        INVOICE.copy(lines = listOf(tubes, garments.copy(origin = Origin("CN")))),
    )
}

class CreateIT : StoreIT() {
    private val first = DeclarationId(1)

    @Test
    fun `a new invoice is stored as a draft with its first history row`() {
        store.create(RequestId("r-1"), INVOICE, ALEX) shouldBe CreateResult.Created(newDraft(first, INVOICE))
        store.find(first) shouldBe newDraft(first, INVOICE)
        version(first) shouldBe 1
        history(first) shouldBe listOf(Change(1, "DRAFT", "Alex Example", NOW))
    }

    @Test
    fun `a new declaration is not stored when its history row fails, and the same request works later`() {
        plantError("TRIGGER planted BEFORE INSERT ON history")
        failsAsPlanted { store.create(RequestId("r-1"), INVOICE, ALEX) }
        count("declaration") shouldBe 0
        removePlantedError()
        created()
        count("history") shouldBe 1
    }

    @Test
    fun `the same request twice gives one declaration`() {
        created()
        store.create(RequestId("r-1"), INVOICE, Person("Kim Sample")) shouldBe
            CreateResult.CreatedBefore(newDraft(first, INVOICE))
        count("declaration") shouldBe 1
        count("history") shouldBe 1
    }

    @Test
    fun `the same request later gives the declaration as it is now`() {
        val approved = approve(created(), 2, APPROVE_GARMENTS)
        store.create(RequestId("r-1"), INVOICE, ALEX) shouldBe CreateResult.CreatedBefore(approved)
        version(first) shouldBe 2
    }

    @Test
    fun `another invoice with the same request id is an error`() {
        created()
        OTHER_INVOICES.forEach { other ->
            withClue(other) { store.create(RequestId("r-1"), other, ALEX) shouldBe CreateResult.OtherInvoice }
        }
        store.find(first) shouldBe newDraft(first, INVOICE)
        count("declaration") shouldBe 1
        count("history") shouldBe 1
    }

    @Test
    fun `another request id gives another declaration, also for the same invoice`() {
        created("r-1")
        val second = created("r-2")
        store.find(second) shouldBe newDraft(second, INVOICE)
        count("declaration") shouldBe 2
    }

    @Test
    fun `the same request from several callers at once gives one declaration`() {
        val start = CyclicBarrier(CALLERS)
        val pool = Executors.newFixedThreadPool(CALLERS)
        val request = Callable {
            start.await()
            store.create(RequestId("r-1"), INVOICE, ALEX)
        }
        val results = try {
            pool.invokeAll(List(CALLERS) { request }).map { it.get() }
        } finally {
            pool.shutdown()
        }
        results.filterIsInstance<CreateResult.Created>() shouldHaveSize 1
        results.filterIsInstance<CreateResult.CreatedBefore>() shouldHaveSize CALLERS - 1
        count("declaration") shouldBe 1
        count("history") shouldBe 1
    }
}
