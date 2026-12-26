package dev.docket.structure

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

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
            val i = text.toDoubleOrNull()
            val j = Random.nextDouble()
            val k = amounts.average().toLong()
            val l = Math.random()
            val m = duty.jsonPrimitive.double
            val n = duty.jsonPrimitive.floatOrNull
            val doubled = 1..2
            """,
        )
        binaryFraction(file) shouldBe (2..12).toList()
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
            val f = InstantSource.system().instant()
            val g = Calendar.getInstance()
            val h = GregorianCalendar()
            val i = IsoChronology.INSTANCE.dateNow()
            val j = Date()
            val k = Clock.tickSeconds(zone)
            val l = Clock.System.now()
            val m = times.map(Instant::now)
            val n = measureTimeMillis { work() }
            val o = measureTime { work() }
            val p = TimeSource.Monotonic.markNow()
            val q = Instant.now(clock)
            val r = LocalDate.now(settings.clock)
            val t = LocalDate.now(clock.withZone(ZoneOffset.UTC))
            val s = clock.instant()
            """,
        )
        systemClock(file) shouldBe (1..16).toList()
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
            val e = "api.zoll.de"
            val f = "service.douane.nl"
            val g = "api.customs.gov.au"
            val h = "dns:///customs"
            val i = "wss://office"
            val j = "office.example.dev"
            val k = "zoll.de."
            val l = "2a00:1450:4001::200e"
            val local = "127.0.0.1"
            val type = "org.example.net.Client"
            val sql = "WHERE d.id = :id AND n.at < :now AND l.no = 1"
            val files = "tariff/SOURCES.md and tools/record-tariff.sh"
            val setting = "docket.office.url"
            val time = "12:30:45"
            val words = "e.g. a heading"
            """,
        )
        internetAddress(file) shouldBe (1..13).toList()
    }

    @Test
    fun `a file with more than 300 lines is found`() {
        val line = "val a = 1\n"
        tooLong(SourceFile("Long.kt", line.repeat(300))).shouldBeEmpty()
        tooLong(SourceFile("TooLong.kt", line.repeat(301))) shouldBe listOf(301)
    }

    @Test
    fun `only a configuration outside the domain may read the system clock`() {
        val code = "val clock = Clock.systemUTC()\n"
        val inService = "docket-service/src/main/kotlin/ClockConfiguration.kt"
        val inDomain = "docket-domain/src/main/kotlin/ClockConfiguration.kt"
        breaks(SourceFile(inService, code)).shouldBeEmpty()
        breaks(SourceFile(inDomain, code)) shouldBe listOf("$inDomain:1 reads a system clock")
    }

    @Test
    fun `every rule reaches the main code`() {
        val kotlin = planted(
            """
            val a = names.first()!!
            val b = GlobalScope
            val c = runBlocking { }
            val d = 0.06
            val e = Instant.now()
            val f = "http://office"
            """,
        )
        val long = SourceFile("fake-office/src/main/kotlin/Long.kt", "val a = 1\n".repeat(301))
        val longTest = SourceFile("fake-office/src/test/kotlin/LongTest.kt", "val a = 1\n".repeat(301))
        val java = SourceFile("fake-office/src/main/java/Planted.java", "class Planted {}\n")
        listOf(kotlin, long, longTest, java).flatMap(::breaks) shouldBe listOf(
            "docket-service/src/main/kotlin/Planted.kt:1 forces a value with !!",
            "docket-service/src/main/kotlin/Planted.kt:2 uses GlobalScope",
            "docket-service/src/main/kotlin/Planted.kt:3 uses runBlocking outside main",
            "docket-service/src/main/kotlin/Planted.kt:4 uses a binary fraction",
            "docket-service/src/main/kotlin/Planted.kt:5 reads a system clock",
            "docket-service/src/main/kotlin/Planted.kt:6 has an internet address",
            "fake-office/src/main/kotlin/Long.kt:301 has more than 300 lines",
            "fake-office/src/test/kotlin/LongTest.kt:301 has more than 300 lines",
            "fake-office/src/main/java/Planted.java:1 is not Kotlin",
        )
    }

    @Test
    fun `Kotlin and Java of main code and tests are read`(@TempDir root: File) {
        val sources = listOf("a/src/main/kotlin/A.kt", "a/src/main/java/B.java", "b/src/test/kotlin/C.kt")
        (sources + "b/build/generated/D.kt").forEach { root.resolve(it).apply { parentFile.mkdirs() }.writeText("") }
        projectFiles(root).map { it.path } shouldContainExactlyInAnyOrder sources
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
