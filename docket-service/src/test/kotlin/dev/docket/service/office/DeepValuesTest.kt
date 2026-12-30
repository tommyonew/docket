package dev.docket.service.office

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DeepValuesTest {
    private fun lists(depth: Int, inside: String = "") = "[".repeat(depth) + inside + "]".repeat(depth)

    @Test
    fun `what lies 20 values deep stays, and what lies deeper goes`() {
        lists(20, "1").withoutDeepValues() shouldBe lists(20, "1")
        lists(21, "1").withoutDeepValues() shouldBe lists(21)
        lists(500, "1").withoutDeepValues() shouldBe lists(21)
        ("""{"a":""".repeat(30) + "1" + "}".repeat(30)).withoutDeepValues() shouldBe
            """{"a":""".repeat(20) + "{" + "}".repeat(21)
    }

    @Test
    fun `brackets inside a text do not count, whether they open or close`() {
        listOf("[[[", "]]]", "{{{", "}}}", """\"]]]""", """]]]\\""").forEach { text ->
            withClue(text) {
                """["$text",${lists(30, "1")}]""".withoutDeepValues() shouldBe """["$text",${lists(20)}]"""
            }
        }
    }
}
