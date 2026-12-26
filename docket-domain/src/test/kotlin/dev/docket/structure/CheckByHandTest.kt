package dev.docket.structure

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

private const val MONEY = "docket-domain/src/main/kotlin/dev/docket/domain/money/Money.kt"
private const val SIGNATURE = "Co-Authored-By: Claude Opus <noreply@anthropic.com>"
private val EMPTY = """
    package dev.docket.domain.money

    import java.time.Instant

    /** Half a penny goes up: a = b { c } // see D11 */
    @JvmInline
    public value class Pence(public val value: Long)

    public operator fun Pence.times(rate: Rate): Pence = TODO("by hand")

    public fun Pence.splitBy(weights: List<Pence>): List<Pence> {
        TODO("by hand")
    }

    public enum class Step { SEND, ASK }

    public fun interface Tariff { public fun find(code: Code): Entry? }

    public sealed interface Sent : Declaration {
        public val total: Pence get() = TODO("by hand")
        public fun release(at: Instant): Released
    }

    public data class Filing internal constructor(override val id: Id, val of: (Long) -> Long) : Sent {
        override fun release(at: Instant): Released = TODO("by hand")
    }
""".trimIndent()
private const val WRITTEN = "class Pence(val value: Long)\n\nfun Pence.plus(other: Pence): Pence = Pence(value)\n"

/** Runs the script in a small repository of its own. */
class CheckByHandTest {
    private val script = projectRoot.resolve("tools/check-by-hand.sh").path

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

    @ParameterizedTest
    @ValueSource(
        strings = [
            "class Pence(val value: Long) { constructor(text: String) : this(text.toLong()) { check(value > 0) } }",
            "fun half(a: Long): Long = TODO(\"by hand\") + a / 2",
            "fun half(@Named(Pence::class) a: Long): Long { return a / 2 }",
            "enum class Half(val of: (Long) -> Long) { DOWN({ it / 2 }) }",
            "enum class Half { DOWN { override fun of(a: Long) = TODO(\"by hand\") } }",
            "class Half(val a: Long = 2)",
            "class Half : Rounding(2)",
            "class Half { init { println() } }",
            "val half: Long by source",
        ],
    )
    fun `Claude may not hide code between the signatures`(code: String) {
        write(MONEY, "$code\n")
        commit("signatures", SIGNATURE)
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
    fun `Claude may not empty a file that Tommy has written`() {
        write(MONEY, WRITTEN)
        commit("money")
        write(MONEY, EMPTY)
        commit("signatures", SIGNATURE)
        refusal() shouldContain MONEY
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Co-Authored-By: Claude <claude@example.com>",
            "Co-Authored-By: Opus <noreply@anthropic.com>",
            "Claude-Session: https://claude.ai/code/session",
        ],
    )
    fun `each line of the signature counts`(signature: String) {
        write(MONEY, WRITTEN)
        commit("money", signature)
        refusal() shouldContain MONEY
    }

    @Test
    fun `a commit by Claude as author counts`() {
        write(MONEY, WRITTEN)
        commit("money")
        git("commit", "--quiet", "--amend", "--no-edit", "--author=Claude <claude@example.com>")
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
    fun `a merge that Claude signs may not lose the work of Tommy`() {
        git("switch", "--quiet", "--create", "slice/S02")
        write(MONEY, WRITTEN)
        commit("money")
        git("switch", "--quiet", "main")
        git("merge", "--quiet", "--strategy=ours", "--message", "merge\n\n$SIGNATURE", "slice/S02")
        refusal() shouldContain MONEY
    }

    @Test
    fun `a merge that Claude signs may not choose between two versions of Tommy`() {
        git("switch", "--quiet", "--create", "slice/S02")
        write(MONEY, WRITTEN)
        commit("money")
        git("switch", "--quiet", "main")
        write(MONEY, "$WRITTEN// another way\n")
        commit("money in another way")
        git("merge", "--quiet", "--strategy=ours", "--message", "merge\n\n$SIGNATURE", "slice/S02")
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
}
