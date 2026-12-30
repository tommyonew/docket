package dev.docket.service.demo

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private const val LONGEST_WAIT_SECONDS = 20L

/** The service logs one line for each change. They go between the lines of the story, and the story waits for them. */
internal class ServiceLog(private val tell: (String) -> Unit) : AutoCloseable {
    private val lines = LinkedBlockingQueue<String>()
    private val logger = LoggerFactory.getLogger("dev.docket.service.store") as Logger
    private val appender = object : AppenderBase<ILoggingEvent>() {
        override fun append(event: ILoggingEvent) {
            tell("      service | ${event.formattedMessage}")
            lines += event.formattedMessage
        }
    }

    init {
        appender.start()
        logger.addAppender(appender)
        logger.isAdditive = false
    }

    /** Skips the lines before it. */
    suspend fun waitFor(text: String) = withContext(Dispatchers.IO) {
        val found = generateSequence { lines.poll(LONGEST_WAIT_SECONDS, TimeUnit.SECONDS) }.any { text in it }
        check(found) { "the service was silent for $LONGEST_WAIT_SECONDS seconds and did not say '$text'" }
    }

    override fun close() {
        logger.isAdditive = true
        logger.detachAppender(appender)
    }
}
