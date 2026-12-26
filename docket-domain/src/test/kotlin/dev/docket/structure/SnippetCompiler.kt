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

/** The names of the errors that the Kotlin compiler reports for one file, for example `NO_ELSE_IN_WHEN`. */
internal fun compilerErrors(snippet: File): List<String> {
    val output = createTempDirectory("snippet").toFile()
    val arguments = K2JVMCompilerArguments().apply {
        freeArgs = listOf(snippet.path)
        destination = output.path
        // The snippet sees what the tests see: the compiled domain and the standard library.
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
    check(errors.hasErrors() == (exitCode != ExitCode.OK)) { "The compiler ended with $exitCode: ${errors.names}" }
    return errors.names
}

private class ErrorCollector : MessageCollector {
    private val found = mutableListOf<String>()
    val names: List<String> get() = found

    override fun clear() = found.clear()

    override fun hasErrors(): Boolean = found.isNotEmpty()

    override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
        // A message without a name, such as a crash of the compiler, stays as it is. So it never equals a name.
        if (severity.isError) found += diagnosticName.find(message)?.groupValues?.get(1) ?: message
    }
}
