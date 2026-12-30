package dev.docket.office

import java.time.Clock

private val PORTS = 0..65_535

/** What the office is started with when it runs alone. */
class OfficeConfiguration private constructor(val seed: Long, val port: Int) {
    /** The only place of this program that reads the clock of the system. */
    private val clock: Clock = Clock.systemUTC()

    fun startOffice(watcher: Watcher): OfficeServer = OfficeServer(port, clock, FaultPlan(seed), watcher)

    companion object {
        /** Null unless [args] are a seed and a port. */
        fun from(args: List<String>): OfficeConfiguration? {
            if (args.size != 2) return null
            val seed = args[0].toLongOrNull() ?: return null
            val port = args[1].toIntOrNull()?.takeIf { it in PORTS } ?: return null
            return OfficeConfiguration(seed, port)
        }
    }
}
