package dev.docket.structure

import org.jetbrains.kotlin.com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens
import java.io.File

/** One Kotlin file, split by the lexer of the compiler. So a rule never takes a comment or a text for code. */
internal class SourceFile(val path: String, val text: String) {
    /** The text with blanks for comments and string contents. Every character keeps its place. */
    val code: String

    /** The opposite: only the contents of strings. */
    val strings: String

    /** The lines with a number such as `0.06` or `2f`. */
    val fractionLines: List<Int>

    init {
        val code = StringBuilder()
        val strings = StringBuilder()
        val fractions = mutableListOf<Int>()
        val lexer = KotlinLexer()
        lexer.start(text)
        // A var, because the lexer of the compiler is a cursor.
        var type: IElementType? = lexer.tokenType
        while (type != null) {
            val token = lexer.tokenText
            val isString = type == KtTokens.REGULAR_STRING_PART
            code.append(if (isString || type in KtTokens.COMMENTS) blank(token) else token)
            strings.append(if (isString) token else blank(token))
            if (type == KtTokens.FLOAT_LITERAL) fractions += lineAt(lexer.tokenStart)
            lexer.advance()
            type = lexer.tokenType
        }
        this.code = code.toString()
        this.strings = strings.toString()
        fractionLines = fractions
    }

    val isMain: Boolean get() = "/src/main/" in path

    fun lineAt(offset: Int): Int = text.substring(0, offset).count { it == '\n' } + 1

    private fun blank(token: String): String = token.replace(Regex("[^\n]"), " ")
}

/** All Kotlin files of the four modules, tests included. */
internal fun projectFiles(): List<SourceFile> {
    val root = File(checkNotNull(System.getProperty("docket.root")) { "Gradle sets docket.root" })
    return root.listFiles().orEmpty()
        .map { it.resolve("src") }
        .flatMap { src -> src.walk().filter { it.isFile && it.extension == "kt" } }
        .map { SourceFile(it.relativeTo(root).invariantSeparatorsPath, it.readText()) }
}
