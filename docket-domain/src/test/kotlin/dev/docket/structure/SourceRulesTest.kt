package dev.docket.structure

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Every rule meets a planted file that breaks it, next to lines that only look like a break. */
class SourceRulesTest {
    @Test
    fun `a forced value is found`() {
        val file = planted(
            """
            // names.first()!! in a comment
            val hint = "wait!!"
            val first = names.first()!!
            val inText = "${'$'}{names.last()!!}"
            """,
        )
        forcedValue(file) shouldBe listOf(3, 4)
    }

    @Test
    fun `the global scope is found`() {
        val file = planted(
            """
            // GlobalScope in a comment
            val job = GlobalScope.launch { work() }
            """,
        )
        globalScope(file) shouldBe listOf(2)
    }

    @Test
    fun `blocking for a coroutine is found outside main`() {
        val file = planted(
            """
            import kotlinx.coroutines.runBlocking
            import kotlinx.coroutines.runBlocking as wait

            fun main() = runBlocking {
                work()
            }

            fun work() = runBlocking { }

            fun main(args: Array<String>) {
                runBlocking { work() }
            }

            class Worker {
                fun main() = runBlocking { work() }
            }
            """,
        )
        blockingOutsideMain(file) shouldBe listOf(2, 8, 15)
    }

    @Test
    fun `a binary fraction is found`() {
        val file = planted(
            """
            // Double in a comment
            val a: Double = b
            val c: Float = d
            val e = f.toDouble()
            val g = 0.06
            val h = 2f
            val doubled = 1..2
            """,
        )
        binaryFraction(file) shouldBe listOf(2, 3, 4, 5, 6)
    }

    @Test
    fun `a system clock is found`() {
        val file = planted(
            """
            val a = Clock.systemUTC()
            val b = Instant.now()
            val c = LocalDate.now(ZoneOffset.UTC)
            val d = System.currentTimeMillis()
            val e = System.nanoTime()
            val f = Instant.now(clock)
            """,
        )
        systemClock(file) shouldBe listOf(1, 2, 3, 4, 5)
    }

    @Test
    fun `an internet address is found`() {
        val file = planted(
            """
            // See https://www.gov.uk/guidance
            val a = "http://office"
            val b = "www.trade-tariff.service.gov.uk"
            val c = "tariff.example.com:443"
            val d = "51.140.0.1"
            val e = "127.0.0.1"
            val f = "org.example.net.Client"
            """,
        )
        internetAddress(file) shouldBe listOf(1, 2, 3, 4, 5)
    }

    @Test
    fun `a file with more than 300 lines is found`() {
        val line = "val a = 1\n"
        tooLong(SourceFile("Long.kt", line.repeat(300))).shouldBeEmpty()
        tooLong(SourceFile("TooLong.kt", line.repeat(301))) shouldBe listOf(301)
    }

    @Test
    fun `only the configuration may read the system clock`() {
        val code = "val clock = Clock.systemUTC()\n"
        breaks(SourceFile("docket-service/src/main/kotlin/ClockConfiguration.kt", code)).shouldBeEmpty()
        breaks(SourceFile("docket-service/src/main/kotlin/ClockUser.kt", code)) shouldBe
            listOf("docket-service/src/main/kotlin/ClockUser.kt:1 reads a system clock")
    }

    @Test
    fun `the project keeps every rule`() {
        val files = projectFiles()
        files.map { it.path } shouldContain "docket-service/src/main/kotlin/dev/docket/service/DocketApplication.kt"
        files.flatMap(::breaks).joinToString("\n") shouldBe ""
    }

    private fun planted(code: String) =
        SourceFile("docket-service/src/main/kotlin/Planted.kt", code.trimIndent() + "\n")
}
