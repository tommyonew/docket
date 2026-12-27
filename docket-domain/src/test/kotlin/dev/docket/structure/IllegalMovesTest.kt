package dev.docket.structure

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File

/** The one error of each wrong snippet, and the code where the compiler found it. */
private val expected = mapOf(
    "FileADraft.kt" to "UNRESOLVED_REFERENCE at file(at)",
    "FileWithoutBroker.kt" to "UNRESOLVED_REFERENCE at file(at)",
    "ReleaseBeforeAccept.kt" to "UNRESOLVED_REFERENCE at release(at)",
    "AcceptTwice.kt" to "UNRESOLVED_REFERENCE at accept(mrn, at)",
    "ApproveAfterFiling.kt" to "UNRESOLVED_REFERENCE at approve(1, approval, tariff, on)",
    "ChangeAnAmount.kt" to "INVISIBLE_REFERENCE at copy(assessment = cheaper)",
    "MakeAState.kt" to "INVISIBLE_REFERENCE at Ready(id, invoice, approvals, assessment)",
    "MakeAnLrn.kt" to "ARGUMENT_TYPE_MISMATCH at \"DK000000000001\")",
    "ReadTheMrnTooEarly.kt" to "UNRESOLVED_REFERENCE at mrn",
    "ForgottenState.kt" to "NO_ELSE_IN_WHEN at when (declaration) {",
    "PlainLongAsPence.kt" to "ARGUMENT_TYPE_MISMATCH at 800_000L, Origin(\"US\"))",
)

private val wrong = File("src/test/snippets/wrong")

class IllegalMovesTest {
    @TestFactory
    fun `a wrong move does not compile, for this one reason`(): List<DynamicTest> {
        val errors = compilerErrors(wrong)
        return expected.map { (snippet, error) -> dynamicTest(snippet) { errors[snippet] shouldBe listOf(error) } }
    }

    @Test
    fun `every wrong move has its expected error`() {
        wrong.list().orEmpty().toSet() shouldBe expected.keys
    }

    @Test
    fun `the same moves compile from the state that has them`() {
        compilerErrors(File("src/test/snippets/legal")) shouldBe emptyMap()
    }
}
