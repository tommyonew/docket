package dev.docket.service.work

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.awaitCancellation
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private val SHORT: Duration = Duration.ofMillis(1)

class WorkTimerTest {
    private val rounds = LinkedBlockingQueue<Int>()
    private val count = AtomicInteger()
    private val started = mutableListOf<WorkTimer>()

    private fun nextRound(): Int? = rounds.poll(10, TimeUnit.SECONDS)

    private fun started(tick: Duration = SHORT, work: suspend () -> Unit = {}): WorkTimer {
        val timer = WorkTimer("planted work", tick) {
            val round = count.incrementAndGet()
            rounds += round
            work()
        }
        started += timer
        timer.start()
        return timer
    }

    private fun stopAndWait(timer: WorkTimer) {
        val stopped = CountDownLatch(1)
        timer.stop { stopped.countDown() }
        stopped.await(10, TimeUnit.SECONDS) shouldBe true
    }

    @AfterEach
    fun stopAll() = started.forEach { if (it.isRunning) stopAndWait(it) }

    @Test
    fun `it works again and again until it is stopped`() {
        val timer = started()
        timer.isRunning shouldBe true
        listOf(nextRound(), nextRound(), nextRound()) shouldBe listOf(1, 2, 3)
        stopAndWait(timer)
        timer.isRunning shouldBe false
        val last = count.get()
        rounds.clear()
        rounds.poll(50, TimeUnit.MILLISECONDS) shouldBe null
        count.get() shouldBe last
    }

    @Test
    fun `it pauses after each time`() {
        started(tick = Duration.ofHours(1))
        nextRound() shouldBe 1
        rounds.poll(200, TimeUnit.MILLISECONDS) shouldBe null
    }

    @Test
    fun `an error is one line in the log, and the next time comes all the same`() {
        val logger = LoggerFactory.getLogger(WorkTimer::class.java) as Logger
        val written = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(written)
        try {
            started { if (count.get() == 1) error("planted\nerror") }
            listOf(nextRound(), nextRound()) shouldBe listOf(1, 2)
        } finally {
            logger.detachAppender(written)
        }
        val line = written.list.single().formattedMessage
        line shouldContain "planted work failed"
        line shouldContain "planted error"
        line shouldNotContain "\n"
    }

    @Test
    fun `a stop ends the work that is running, and calls back only after its end`() {
        val seen = LinkedBlockingQueue<String>()
        val timer = started {
            try {
                awaitCancellation()
            } finally {
                seen += "ended"
            }
        }
        nextRound() shouldBe 1
        timer.stop { seen += "called back" }
        listOf(seen.poll(10, TimeUnit.SECONDS), seen.poll(10, TimeUnit.SECONDS)) shouldBe listOf("ended", "called back")
    }

    @Test
    fun `a stop without a callback ends it too`() {
        val ended = CountDownLatch(1)
        val timer = started {
            try {
                awaitCancellation()
            } finally {
                ended.countDown()
            }
        }
        nextRound() shouldBe 1
        timer.stop()
        ended.await(10, TimeUnit.SECONDS) shouldBe true
        timer.isRunning shouldBe false
    }

    @Test
    fun `it can start again after a stop`() {
        val timer = started()
        nextRound() shouldBe 1
        stopAndWait(timer)
        rounds.clear()
        timer.start()
        (nextRound() != null) shouldBe true
    }

    @Test
    fun `a stop without a start calls back too, or the end of the service would wait for it`() {
        stopAndWait(WorkTimer("planted work", SHORT) {})
    }

    @Test
    fun `a pause of nothing is refused, because it would never rest`() {
        shouldThrow<IllegalArgumentException> { WorkTimer("planted work", Duration.ZERO) {} }
    }
}
