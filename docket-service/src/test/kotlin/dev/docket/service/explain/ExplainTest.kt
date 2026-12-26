package dev.docket.service.explain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Path

/** Runs the program as `make explain` does, in a process of its own. */
class ExplainTest {
    private class Run(val exit: Int, val output: String, val errors: String)

    private fun explain(vararg words: String): Run {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val errors = File.createTempFile("explain", ".txt")
        val process = ProcessBuilder(
            listOf(java, "-Dfile.encoding=UTF-8", "-cp", classpath, "dev.docket.service.explain.ExplainKt") + words,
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
}
