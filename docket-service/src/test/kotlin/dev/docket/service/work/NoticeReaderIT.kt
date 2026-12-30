package dev.docket.service.work

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.Released
import dev.docket.office.Course
import dev.docket.office.NoticeFault
import dev.docket.office.OfficeServer
import dev.docket.office.SendFault
import dev.docket.service.office.NoticesResult
import dev.docket.service.office.newNotice
import dev.docket.service.office.noticeJson
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.LEASE
import dev.docket.service.store.NoticeRows
import dev.docket.service.store.NoticeStore
import dev.docket.service.store.SendOrderRows
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.time.Duration
import kotlin.random.Random

/** The reader with the real database and the fake office over the network. */
class NoticeReaderIT : WorkerIT() {
    private val notices =
        NoticeStore(NoticeRows(jdbc), DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, clock)

    private fun read(reader: NoticeReader = NoticeReader(notices, client())) = runBlocking { reader.readNew() }

    private fun state(lrn: Lrn): Declaration? = store.find(lrn.declaration)

    private fun states(lrn: Lrn): List<String> = history(lrn.declaration).map { it.state }.drop(3)

    @Test
    fun `a filed declaration is accepted and released`() {
        val lrn = filed()
        work()
        read()
        states(lrn) shouldBe listOf("FILING")
        passes(Duration.ofSeconds(10))
        read()
        states(lrn) shouldBe listOf("FILING", "ACCEPTED")
        passes(Duration.ofSeconds(50))
        read()
        states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED")
        state(lrn).shouldBeInstanceOf<Released>().releasedAt shouldBe clock.time
    }

    @Test
    fun `B6 to B8 - each declaration still ends where the office decided`() {
        listOf(null, NoticeFault.TWICE, NoticeFault.RELEASED_FIRST, NoticeFault.LATE).forEachIndexed { index, fault ->
            listOf(false, true).forEach { isRefused ->
                office.faults.course = { Course(isRefused, fault) }
                val lrn = filed("r-$index-$isRefused")
                work()
                // Each notice is read in a round of its own, and the last one comes six hours late.
                listOf(10L, 50, 30, 6 * 3600).forEach {
                    passes(Duration.ofSeconds(it))
                    read()
                }
                val end = if (isRefused) listOf("FILING", "REFUSED") else listOf("FILING", "ACCEPTED", "RELEASED")
                withClue("$fault, refused: $isRefused") { states(lrn) shouldBe end }
            }
        }
    }

    @Test
    fun `released and accepted in one round end in released, also when released came first`() {
        office.faults.course = { Course(isRefused = false, NoticeFault.RELEASED_FIRST) }
        val lrn = filed()
        work()
        passes(Duration.ofHours(1))
        read()
        states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED")
    }

    @Test
    fun `any order and any number of copies ends in released`() {
        val random = Random(seed = 10)
        repeat(20) { round ->
            val lrn = filed("r-$round")
            val mrn = "26GB${"$round".padStart(14, '0')}"
            val ids = List(random.nextInt(2, 9)) { if (it % 2 == 0) "ACCEPTED" else "RELEASED" }.shuffled(random)
            ids.forEachIndexed { index, kind ->
                val number = round * 10L + index + 1
                notices.collect(listOf(newNotice(noticeJson(number, kind, lrn.text, mrn = mrn))))
                if (random.nextBoolean()) read()
            }
            read()
            withClue(ids) { states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED") }
        }
    }

    @Test
    fun `a crash after the notices were stored loses nothing, also when the office is gone`() {
        val lrn = filed()
        work()
        passes(Duration.ofHours(1))
        notices.collect(runBlocking { client().noticesAfter(0) }.shouldBeInstanceOf<NoticesResult.Page>().notices)
        office.close()
        states(lrn) shouldBe listOf("FILING")
        read()
        states(lrn) shouldBe listOf("FILING", "ACCEPTED", "RELEASED")
    }

    @Test
    fun `more notices than one page has are read in one round`() {
        val lrns = (1..51).map { filed("r-$it") }
        work()
        passes(Duration.ofHours(1))
        read()
        count("notice") shouldBe 102
        lrns.map { state(it) is Released } shouldBe lrns.map { true }
    }

    @Test
    fun `a notice that comes before the answer to the sending settles the order`() {
        office.faults.ofSending = { _, _ -> SendFault.LostAnswer }
        val lrn = filed()
        work()
        order(lrn).status shouldBe "WAITING"
        passes(Duration.ofSeconds(10))
        read()
        order(lrn).status shouldBe "RECEIVED"
        passes(LEASE)
        work()
        office.faults.sent.size shouldBe 1
    }

    @Test
    fun `one declaration whose notice cannot be applied stops no other one`() {
        val lrns = (1..3).map { filed("r-$it") }
        work()
        passes(Duration.ofSeconds(10))
        jdbc.sql(
            """
            CREATE FUNCTION planted() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN
                IF NEW.id = 1 THEN RAISE EXCEPTION ''planted''; END IF; RETURN NEW; END'
            """,
        ).update()
        jdbc.sql("CREATE TRIGGER planted BEFORE UPDATE ON declaration FOR EACH ROW EXECUTE FUNCTION planted()").update()
        val line = logged { read() }.single()
        // Four are sent at the same time, so the office gives the numbers in any order.
        val id = jdbc.sql("SELECT notice_id FROM notice WHERE status = 'WAITING'").query(String::class.java).single()
        line shouldStartWith "ERROR the notices $id cannot be applied: "
        lrns.map { states(it).last() } shouldBe listOf("FILING", "ACCEPTED", "ACCEPTED")
        removePlantedError()
        read()
        lrns.map { states(it).last() } shouldBe listOf("ACCEPTED", "ACCEPTED", "ACCEPTED")
    }

    @Test
    fun `an office that is away is one line in the log, and one more when it is back`() {
        val reader = NoticeReader(notices, client())
        val port = office.url.substringAfterLast(":").toInt()
        office.close()
        logged { repeat(3) { read(reader) } } shouldBe
            listOf("WARN the notices after 0 cannot be read: the office cannot be reached")
        OfficeServer(port, clock, office.faults).use {
            logged { repeat(2) { read(reader) } } shouldBe listOf("INFO the notices can be read again")
        }
    }

    private fun logged(work: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger(NoticeReader::class.java) as Logger
        val written = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(written)
        try {
            work()
        } finally {
            logger.detachAppender(written)
        }
        return written.list.map { "${it.level} ${it.formattedMessage}" }
    }
}
