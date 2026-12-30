package dev.docket.service.grpc

import com.google.protobuf.timestamp
import dev.docket.api.v1.ListForPersonReply
import dev.docket.api.v1.ListForPersonReply.NoticeConflict
import dev.docket.api.v1.ListForPersonReplyKt.noticeConflict
import dev.docket.api.v1.ListForPersonReplyKt.orderForPerson
import dev.docket.api.v1.ListForPersonReplyKt.unclearDeclaration
import dev.docket.api.v1.Reason.Kind
import dev.docket.api.v1.listForPersonRequest
import dev.docket.api.v1.reason
import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.office.NoticeId
import dev.docket.service.office.newNotice
import dev.docket.service.office.noticeJson
import dev.docket.service.store.APPROVE_GARMENTS
import dev.docket.service.store.APPROVE_TUBES
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.NOW
import dev.docket.service.store.NoticeRows
import dev.docket.service.store.NoticeStore
import dev.docket.service.store.PersonStore
import dev.docket.service.store.SendOrderIT
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.TryResult
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

class ListForPersonIT : SendOrderIT() {
    private val notices =
        NoticeStore(NoticeRows(jdbc), DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, clock)
    private val service =
        ServedInProcess(store, PersonStore(DeclarationRows(jdbc), SendOrderRows(jdbc), NoticeRows(jdbc)))

    @AfterEach
    fun stop() = service.close()

    private fun list(): ListForPersonReply = service.call { listForPerson(listForPersonRequest {}) }

    private fun at(time: Instant) = timestamp { seconds = time.epochSecond }

    private fun unclear(request: String): DeclarationId = created(request).also { id ->
        approve(id, 2, APPROVE_GARMENTS)
        approve(id, 1, APPROVE_TUBES.copy(documents = emptySet()))
    }

    private fun collectAndApply(vararg json: String) {
        val page = json.map(::newNotice)
        notices.collect(page)
        page.forEach { notices.apply(it.id) }
    }

    @Test
    fun `what goes well is not on the list`() {
        created("r-1")
        ready("r-2")
        val lrn = filed("r-3")
        filed("r-4")
        collectAndApply(noticeJson(1, "RELEASED", lrn.text), noticeJson(2, "ACCEPTED", lrn.text))
        collectAndApply(noticeJson(3, "ACCEPTED", lrn.text))
        list() shouldBe ListForPersonReply.getDefaultInstance()
    }

    @Test
    fun `a declaration that needs a broker is there with its reasons, until an approval solves it`() {
        val first = unclear("r-1")
        val second = unclear("r-2")
        list().unclearDeclarationsList shouldBe listOf(first, second).map { id ->
            unclearDeclaration {
                declarationId = id.value
                reference = "INV-7"
                reasons += reason {
                    line = 1
                    kind = Kind.DOCUMENT_MISSING
                    text = service.call { getDeclaration(get(id.value)) }.needsBroker.reasonsList.single().text
                }
            }
        }
        approve(first, 1, APPROVE_TUBES)
        list().unclearDeclarationsList.map { it.declarationId } shouldBe listOf(second.value)
    }

    @Test
    fun `an order that is not sent again is there, the oldest first, until a notice settles it`() {
        val late = filed("r-1")
        passes(Duration.ofSeconds(1))
        val claimed = orders.claim(1).single()
        clock.time = NOW
        val early = filed("r-2")
        orders.finish(orders.claim(1).single(), TryResult.ForPerson("the office cannot read the declaration"))
        passes(Duration.ofSeconds(1))
        orders.finish(claimed, TryResult.ForPerson("too old"))
        list().ordersList shouldBe listOf(
            orderForPerson {
                declarationId = early.declaration.value
                lrn = early.text
                firstSentAt = at(NOW)
                problem = "the office cannot read the declaration"
            },
            orderForPerson {
                declarationId = late.declaration.value
                lrn = late.text
                firstSentAt = at(NOW.plusSeconds(1))
                problem = "too old"
            },
        )
        collectAndApply(noticeJson(1, "ACCEPTED", early.text))
        list().ordersList.map { it.lrn } shouldBe listOf(late.text)
    }

    @Test
    fun `a conflict is there with its reason, also for an LRN that nobody knows`() {
        val lrn = filed()
        collectAndApply(noticeJson(1, "ACCEPTED", "nobody", id = "z-1"), noticeJson(2, "ACCEPTED"))
        passes(Duration.ofSeconds(1))
        collectAndApply(noticeJson(3, "REFUSED", id = "a-3"))
        fun conflict(id: String, about: String, reason: String, time: Instant): NoticeConflict = noticeConflict {
            noticeId = NoticeId(id).text
            this.lrn = about
            why = reason
            receivedAt = at(time)
        }
        list().conflictsList shouldBe listOf(
            conflict("z-1", "nobody", "nothing was filed with its LRN", NOW),
            conflict("a-3", lrn.text, "the office refused it, but it was accepted before", NOW.plusSeconds(1)),
        )
    }
}
