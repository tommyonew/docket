package dev.docket.service.explain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.writeText

private const val PROGRAM = "dev.docket.service.explain.ExplainKt"

/** There a computer writes 8.000 for eight thousand, and the answer must not depend on it. */
private val INDONESIA = listOf("-Duser.language=in", "-Duser.country=ID")

/** Runs the program in a process of its own, and asks make how it would call the program. */
class ExplainTest {
    @TempDir
    private lateinit var programs: Path

    private class Run(val exit: Int, val output: String, val errors: String)

    private fun explain(vararg words: String): Run {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val errors = File.createTempFile("explain", ".txt")
        val process = ProcessBuilder(
            listOf(java, "-Dfile.encoding=UTF-8") + INDONESIA + listOf("-cp", classpath, PROGRAM) + words,
        ).directory(File(System.getProperty("docket.root"))).redirectError(errors).start()
        val output = process.inputStream.bufferedReader().readText()
        return Run(process.waitFor(), output, errors.readText()).also { errors.delete() }
    }

    @Test
    fun `the program prints the explanation`() {
        val run = explain("code=7612100000", "origin=US", "value=8000", "docs=Y053,Y956,Y976", "on=2026-12-26")
        run.exit shouldBe 0
        run.output shouldContain "Duty and VAT together                £2,176.00"
        run.errors shouldBe ""
    }

    @Test
    fun `wrong input is an error with an example, and no amount`() {
        val run = explain("code=7612100000", "origin=US", "value=8", "000", "docs=", "on=2026-12-26")
        run.exit shouldBe 2
        run.output shouldBe ""
        run.errors shouldContain "000"
        run.errors shouldContain "Example: make explain CODE=7612100000"
    }

    @Test
    fun `a day before the file was fetched is an error with both days, and no amount`() {
        val run = explain("code=7612100000", "origin=US", "value=8000", "docs=Y926", "on=2026-12-25")
        run.exit shouldBe 2
        run.output shouldBe ""
        run.errors shouldContain "There is no answer for 2026-12-25."
        run.errors shouldContain "fetched on 2026-12-26"
        run.errors shouldNotContain "Example"
    }

    /**
     * With --dry-run make shows its command and does not start Gradle. Its day comes from a date of this test,
     * which answers for UTC only, like the day in the tariff files.
     */
    private fun make(vararg words: String, target: String = "explain"): Run {
        val date = programs.resolve("date")
        date.writeText("#!/bin/bash\n[[ \"$*\" == \"-u +%F\" ]] && echo 2031-02-03\n")
        date.toFile().setExecutable(true)
        val process = ProcessBuilder(listOf("make", "--dry-run", target) + words)
            .directory(File(System.getProperty("docket.root"))).redirectErrorStream(true)
        process.environment()["PATH"] = "$programs:${System.getenv("PATH")}"
        return process.start().let { Run(it.waitFor(), it.inputStream.bufferedReader().readText(), "") }
    }

    @Test
    fun `make passes every word on`() {
        val run = make("CODE=7612100000", "ORIGIN=US", "VALUE=8000", "DOCS=Y053,Y956", "ON=2026-12-26")
        run.exit shouldBe 0
        run.output shouldContain "'code=7612100000 origin=US value=8000 docs=Y053,Y956 on=2026-12-26'"
    }

    @Test
    fun `without a day make asks for today in UTC`() {
        make("CODE=7612100000", "ORIGIN=US", "VALUE=8000").output shouldContain
            "'code=7612100000 origin=US value=8000 docs= on=2031-02-03'"
    }

    @Test
    fun `make record passes the code on`() {
        make("CODE=7612100000", target = "record").output shouldContain "tools/record-tariff.sh '7612100000'"
    }

    /** ON=$DAY is empty when DAY has no value. The program refuses it, and an answer for today would hide the mistake. */
    @Test
    fun `make does not turn an empty day into today`() {
        make("CODE=7612100000", "ORIGIN=US", "VALUE=8000", "ON=").output shouldContain "docs= on='"
    }

    /** For make $1 is a variable without a value, and 500 pounds would be a wrong answer. */
    @Test
    fun `make does not change a value with a dollar sign`() {
        make("CODE=7612100000", "ORIGIN=US", "VALUE=$1500").output shouldContain "value=$1500 "
        make("CODE=7612100000", "ORIGIN=US", "VALUE=1500$").output shouldContain "value=1500$ "
    }

    /** The shell gives 8 000 to make as VALUE=8 and a second target 000. */
    @Test
    fun `make does not start the program when it cannot pass a word on`() {
        listOf("000", "TRANSPORT=500", "value=9").forEach { word ->
            val run = make("CODE=7612100000", "ORIGIN=US", "VALUE=8", word, "DOCS=Y926")
            run.exit shouldBe 2
            run.output shouldContain word.substringBefore('=')
            run.output shouldNotContain "gradlew"
        }
    }
}
