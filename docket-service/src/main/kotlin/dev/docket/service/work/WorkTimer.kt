package dev.docket.service.work

import dev.docket.service.describe
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.time.delay
import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle
import java.time.Duration

private val log = LoggerFactory.getLogger(WorkTimer::class.java)

/**
 * Does [work] again and again, with a pause of [tick] after each time. Spring starts it last and stops it first, so the
 * database is there as long as it works.
 */
class WorkTimer(private val name: String, private val tick: Duration, private val work: suspend () -> Unit) :
    SmartLifecycle {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val logFailure = CoroutineExceptionHandler { _, error -> log.error("{} failed: {}", name, describe(error)) }

    /** Spring starts and stops from threads of its own. */
    @Volatile
    private var running: Job? = null

    init {
        require(tick > Duration.ZERO) { "$name needs a pause, not $tick" }
    }

    override fun start() {
        running = scope.launch {
            while (true) {
                // An error ends only this one time, for example while the database is away.
                supervisorScope { launch(logFailure) { work() } }
                delay(tick)
            }
        }
    }

    /** Cancels the work that is running. [callback] comes after its end, and nothing here waits for it. */
    override fun stop(callback: Runnable) {
        val job = running ?: return callback.run()
        running = null
        job.invokeOnCompletion { callback.run() }
        job.cancel()
    }

    override fun stop() = stop {}

    override fun isRunning(): Boolean = running != null
}
