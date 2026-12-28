package dev.docket.structure

import org.jetbrains.kotlin.com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens
import java.io.File

/** The root of the repository. Gradle sets it, because each module runs its tests in its own folder. */
internal val projectRoot = File(checkNotNull(System.getProperty("docket.root")) { "Gradle sets docket.root" })

/** One source file, split by the lexer of the compiler. So a rule never takes a comment or a text for code. */
internal class SourceFile(val path: String, val text: String) {
    private val tokens = tokensOf(text)

    /** The text with blanks for comments and string contents. Every character keeps its place. */
    val code: String = tokens.joinToString("") { if (it.isString || it.isComment) blank(it.text) else it.text }

    /** The opposite: only the contents of strings. */
    val strings: String = tokens.joinToString("") { if (it.isString) it.text else blank(it.text) }

    /** The lines with a number such as `0.06` or `2f`. */
    val fractionLines: List<Int> = tokens.filter { it.type == KtTokens.FLOAT_LITERAL }.map { lineAt(it.start) }

    val isMain: Boolean get() = "/src/main/" in path

    val isSql: Boolean get() = path.endsWith(".sql")

    fun lineAt(offset: Int): Int = text.substring(0, offset).count { it == '\n' } + 1

    private fun blank(token: String): String = token.replace(Regex("[^\n]"), " ")
}

private data class Token(val type: IElementType, val text: String, val start: Int) {
    val isString: Boolean get() = type == KtTokens.REGULAR_STRING_PART
    val isComment: Boolean get() = type in KtTokens.COMMENTS
}

private fun tokensOf(text: String): List<Token> {
    val lexer = KotlinLexer()
    lexer.start(text)
    return generateSequence {
        val token = lexer.tokenType?.let { Token(it, lexer.tokenText, lexer.tokenStart) }
        lexer.advance()
        token
    }.toList()
}

/** All source files of the four modules, tests included. */
internal fun projectFiles(root: File = projectRoot): List<SourceFile> = root.listFiles().orEmpty()
    .map { it.resolve("src") }
    .flatMap { src -> src.walk().filter { it.isFile && it.extension in setOf("kt", "java", "sql") } }
    .map { SourceFile(it.relativeTo(root).invariantSeparatorsPath, it.readText()) }
