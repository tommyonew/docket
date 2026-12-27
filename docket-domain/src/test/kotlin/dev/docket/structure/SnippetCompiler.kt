package dev.docket.structure

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import kotlin.io.path.createTempDirectory

private val diagnosticName = Regex("""^\[(\w+)]""")

/**
 * The errors of every file in a folder, for example `UNRESOLVED_REFERENCE at file(at)`. A file without an error is not
 * in the answer. The compiler runs once for the whole folder, because its start is the slow part.
 */
internal fun compilerErrors(folder: File): Map<String, List<String>> {
    val output = createTempDirectory("snippet").toFile()
    val arguments = K2JVMCompilerArguments().apply {
        freeArgs = listOf(folder.path)
        destination = output.path
        // The snippets see what the tests see: the compiled domain and the standard library.
        classpath = System.getProperty("java.class.path")
        noStdlib = true
        noReflect = true
        renderInternalDiagnosticNames = true
    }
    val errors = ErrorCollector()
    val exitCode = try {
        K2JVMCompiler().exec(errors, Services.EMPTY, arguments)
    } finally {
        output.deleteRecursively()
    }
    check(errors.hasErrors() == (exitCode != ExitCode.OK)) { "The compiler ended with $exitCode: ${errors.byFile}" }
    return errors.byFile
}

private class ErrorCollector : MessageCollector {
    private val found = mutableListOf<Pair<String, String>>()
    val byFile: Map<String, List<String>> get() = found.groupBy({ it.first }, { it.second })

    override fun clear() = found.clear()

    override fun hasErrors(): Boolean = found.isNotEmpty()

    override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
        if (!severity.isError) return
        // A message without a name, such as a crash of the compiler, stays as it is. So it never equals a name.
        val name = diagnosticName.find(message)?.groupValues?.get(1) ?: message
        val code = location?.lineContent?.drop(location.column - 1)
        found += File(location?.path ?: "no file").name to "$name at $code"
    }
}
