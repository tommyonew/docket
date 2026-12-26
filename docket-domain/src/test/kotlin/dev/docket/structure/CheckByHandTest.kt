package dev.docket.structure

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val MONEY = "docket-domain/src/main/kotlin/dev/docket/domain/money/Money.kt"
private const val SIGNATURE = "Co-Authored-By: Claude Opus <noreply@anthropic.com>"
private const val EMPTY = "class Pence(val value: Long)\n\nfun Pence.plus(other: Pence): Pence = TODO(\"by hand\")\n"
private const val WRITTEN = "class Pence(val value: Long)\n\nfun Pence.plus(other: Pence): Pence = Pence(value)\n"

/** Runs the script in a small repository of its own. */
class CheckByHandTest {
    @TempDir
    lateinit var repository: File

    @BeforeEach
    fun `start with a plan that lists one file`() {
        git("init", "--quiet", "--initial-branch=main")
        write("PLAN.md", "### 3.1 Written by hand\n\n| File | Slice |\n| --- | --- |\n| `money/Money.kt` | S02 |\n")
        commit("plan", SIGNATURE)
    }

    @Test
    fun `Claude may create the file with empty functions`() {
        write(MONEY, EMPTY)
        commit("signatures", SIGNATURE)
        exitCode() shouldBe 0
    }

    @Test
    fun `Claude may not create the file with a body`() {
        write(MONEY, WRITTEN)
        commit("money", SIGNATURE)
        refusal() shouldContain MONEY
    }

    @Test
    fun `Claude may not change the file`() {
        write(MONEY, EMPTY)
        commit("signatures", SIGNATURE)
        write(MONEY, WRITTEN)
        commit("money", SIGNATURE)
        refusal() shouldContain MONEY
    }

    @Test
    fun `Tommy may change the file`() {
        write(MONEY, EMPTY)
        commit("signatures", SIGNATURE)
        write(MONEY, WRITTEN)
        commit("money")
        exitCode() shouldBe 0
    }

    @Test
    fun `a merge that Claude signs may carry the work of Tommy`() {
        mergeTheWorkOfTommy()
        exitCode() shouldBe 0
    }

    @Test
    fun `a merge that Claude signs may not change the work of Tommy`() {
        mergeTheWorkOfTommy()
        write(MONEY, "$WRITTEN// changed\n")
        git("commit", "--quiet", "--all", "--amend", "--no-edit")
        refusal() shouldContain MONEY
    }

    @Test
    fun `a file that left the list is not checked`() {
        write(MONEY, WRITTEN)
        write("PLAN.md", "### 3.1 Written by hand\n\n| `duty/Assess.kt` | S03 |\n")
        commit("money by Claude, as Tommy asked", SIGNATURE)
        exitCode() shouldBe 0
    }

    @Test
    fun `a plan without a list is an error`() {
        write("PLAN.md", "### 3.1 Written by hand\n")
        commit("plan")
        refusal() shouldContain "PLAN.md"
    }

    private fun mergeTheWorkOfTommy() {
        git("switch", "--quiet", "--create", "slice/S02")
        write(MONEY, WRITTEN)
        commit("money")
        git("switch", "--quiet", "main")
        git("merge", "--quiet", "--no-ff", "--message", "merge\n\n$SIGNATURE", "slice/S02")
    }

    private fun exitCode(): Int = start(script).waitFor()

    private fun refusal(): String {
        val process = start(script)
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor() shouldBe 1
        return output
    }

    private fun write(path: String, text: String) {
        repository.resolve(path).apply { parentFile.mkdirs() }.writeText(text)
    }

    private fun commit(subject: String, signature: String = "") {
        git("add", "--all")
        git("commit", "--quiet", "--message", "$subject\n\n$signature")
    }

    private fun git(vararg arguments: String) {
        val process = start("git", *arguments)
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { "git ${arguments.toList()}: $output" }
    }

    /** Without the settings of the user, so a hook or a signing key changes nothing here. */
    private fun start(vararg command: String): Process {
        val builder = ProcessBuilder(*command).directory(repository).redirectErrorStream(true)
        builder.environment() += mapOf(
            "GIT_CONFIG_GLOBAL" to "/dev/null",
            "GIT_CONFIG_NOSYSTEM" to "1",
            "GIT_AUTHOR_NAME" to "Tommy",
            "GIT_AUTHOR_EMAIL" to "tommy@example.com",
            "GIT_COMMITTER_NAME" to "Tommy",
            "GIT_COMMITTER_EMAIL" to "tommy@example.com",
        )
        return builder.start()
    }

    private val script = File("../tools/check-by-hand.sh").canonicalPath
}
