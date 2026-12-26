package dev.docket.structure

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.File

/** S05 replaces both snippets with moves of a declaration. */
class IllegalMovesTest {
    @Test
    fun `a when that forgets a state does not compile`() {
        compilerErrors(File("src/test/snippets/wrong/ForgottenState.kt")) shouldBe listOf("NO_ELSE_IN_WHEN")
    }

    @Test
    fun `a when over every state compiles`() {
        compilerErrors(File("src/test/snippets/legal/EveryState.kt")).shouldBeEmpty()
    }
}
