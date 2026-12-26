package dev.docket.service.explain

import dev.docket.service.tariff.TariffReader
import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "Example: make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976"

/** Every argument has the form name=value. */
fun main(args: Array<String>) {
    val typed = args.associate { it.substringBefore('=') to it.substringAfter('=') }
    when (val answer = answer(typed, TariffReader(Path.of("tariff")))) {
        is Answer.Explained -> println(answer.text)

        is Answer.NotUnderstood -> {
            System.err.println("${answer.why}\n$USAGE")
            exitProcess(2)
        }
    }
}
