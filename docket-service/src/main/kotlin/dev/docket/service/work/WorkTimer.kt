package dev.docket.service.work

import org.springframework.context.SmartLifecycle
import java.time.Duration

/** Does [work] again and again, with a pause of [tick] after each time, from the start of the service to its end. */
class WorkTimer(private val name: String, private val tick: Duration, private val work: suspend () -> Unit) :
    SmartLifecycle {
    override fun start(): Unit = TODO("$name $tick $work")

    override fun stop(callback: Runnable): Unit = TODO("$callback")

    override fun stop(): Unit = TODO()

    override fun isRunning(): Boolean = TODO()
}
