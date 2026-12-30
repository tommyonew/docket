package dev.docket.office

import java.net.BindException
import kotlin.system.exitProcess

/** The thread of the server keeps the program alive until somebody ends it. */
fun main(args: Array<String>) {
    val configuration = OfficeConfiguration.from(args.toList())
        ?: stop("The office needs a seed and a port. Example: make office SEED=7 PORT=9191")
    val office = try {
        OfficeServer(configuration.port, configuration.clock, FaultPlan(configuration.seed))
    } catch (e: BindException) {
        // Not only a port in use: the system also keeps some ports for itself.
        stop("Port ${configuration.port} cannot be used: ${e.message}. Another one: make office PORT=9192")
    }
    val address = "${office.address.hostString}:${office.address.port}"
    println("The fake customs office is on $address, with the faults of seed ${configuration.seed}.")
}

private fun stop(why: String): Nothing {
    System.err.println(why)
    exitProcess(2)
}
