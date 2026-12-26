package dev.docket.service.explain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Path

private const val PROGRAM = "dev.docket.service.explain.ExplainKt"

/** There a computer writes 8.000 for eight thousand, and the answer must not depend on it. */
private val INDONESIA = listOf("-Duser.language=in", "-Duser.country=ID")

/** Runs the program in a process of its own, and asks make how it would call the program. */
class ExplainTest {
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

    /** With --dry-run make shows its command and does not start Gradle. */
    private fun make(vararg words: String): Run {
        val process = ProcessBuilder(listOf("make", "--dry-run", "explain") + words)
            .directory(File(System.getProperty("docket.root"))).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        return Run(process.waitFor(), output, "")
    }

    @Test
    fun `make passes every word on`() {
        val run = make("CODE=7612100000", "ORIGIN=US", "VALUE=8000", "DOCS=Y053,Y956", "ON=2026-12-26")
        run.exit shouldBe 0
        run.output shouldContain "'code=7612100000 origin=US value=8000 docs=Y053,Y956 on=2026-12-26'"
    }

    /** The shell gives 8 000 to make as VALUE=8 and a second target 000. */
    @Test
    fun `make does not start the program when a value has a space`() {
        val run = make("CODE=7612100000", "ORIGIN=US", "VALUE=8", "000", "DOCS=Y926")
        run.exit shouldBe 2
        run.output shouldContain "000"
        run.output shouldNotContain "gradlew"
    }
}
