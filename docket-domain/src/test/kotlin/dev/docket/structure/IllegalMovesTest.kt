package dev.docket.structure

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File

/** The only errors of each wrong snippet, and the code where the compiler found them. */
private val expected = mapOf(
    "FileADraft.kt" to listOf("UNRESOLVED_REFERENCE at file(at)"),
    "FileWithoutBroker.kt" to listOf("UNRESOLVED_REFERENCE at file(at)"),
    "ReleaseBeforeAccept.kt" to listOf("UNRESOLVED_REFERENCE at release(at)"),
    "AcceptTwice.kt" to listOf("UNRESOLVED_REFERENCE at accept(mrn, at)"),
    "MoveAfterTheDecision.kt" to
        List(3) { "UNRESOLVED_REFERENCE at refuse(problems)" } +
        List(2) { "UNRESOLVED_REFERENCE at accept(mrn, at)" } +
        List(2) { "UNRESOLVED_REFERENCE at release(at)" },
    "ApproveAfterFiling.kt" to List(4) { "UNRESOLVED_REFERENCE at approve(1, approval, tariff, on)" },
    "FileTwice.kt" to List(4) { "UNRESOLVED_REFERENCE at file(at)" },
    "ChangeWithCopy.kt" to
        List(2) { "INVISIBLE_REFERENCE at copy(invoice = smaller)" } +
        List(5) { "INVISIBLE_REFERENCE at copy(assessment = cheaper)" },
    "MakeAState.kt" to listOf(
        "INVISIBLE_REFERENCE at Draft(id, invoice, codes)",
        "INVISIBLE_REFERENCE at NeedsBroker(id, invoice, codes, emptyList())",
        "INVISIBLE_REFERENCE at Ready(id, invoice, codes, sums)",
        "INVISIBLE_REFERENCE at Filing(id, invoice, codes, sums, at)",
        "INVISIBLE_REFERENCE at Accepted(id, invoice, codes, sums, at, mrn, at)",
        "INVISIBLE_REFERENCE at Released(id, invoice, codes, sums, at, mrn, at, at)",
        "INVISIBLE_REFERENCE at Refused(id, invoice, codes, sums, at, emptyList())",
    ),
    "MakeAnLrn.kt" to listOf("ARGUMENT_TYPE_MISMATCH at \"DK000000000001\")"),
    "ReadTheMrnTooEarly.kt" to listOf("UNRESOLVED_REFERENCE at mrn"),
    "ForgottenState.kt" to listOf("NO_ELSE_IN_WHEN at when (declaration) {"),
    "PlainLongAsPence.kt" to listOf("ARGUMENT_TYPE_MISMATCH at 800_000L, Origin(\"US\"))"),
)

private val wrong = File("src/test/snippets/wrong")

class IllegalMovesTest {
    @TestFactory
    fun `a wrong move does not compile, and for no other reason`(): List<DynamicTest> {
        val errors = compilerErrors(wrong)
        return expected.map { (snippet, only) -> dynamicTest(snippet) { errors[snippet] shouldBe only } }
    }

    @Test
    fun `every wrong move has its expected errors`() {
        wrong.list().orEmpty().toSet() shouldBe expected.keys
    }

    @Test
    fun `the same moves compile from the state that has them`() {
        compilerErrors(File("src/test/snippets/legal")) shouldBe emptyMap()
    }
}
