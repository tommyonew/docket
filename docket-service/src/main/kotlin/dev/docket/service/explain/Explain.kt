package dev.docket.service.explain

import dev.docket.service.tariff.TariffReader
import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "Example: make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976"

fun main(args: Array<String>) {
    when (val answered = answer(args.toList(), TariffReader(Path.of("tariff")))) {
        is Answer.Explained -> println(answered.text)

        is Answer.Refused -> TODO()

        is Answer.NotUnderstood -> {
            System.err.println("${answered.why}\n$USAGE")
            exitProcess(2)
        }
    }
}
