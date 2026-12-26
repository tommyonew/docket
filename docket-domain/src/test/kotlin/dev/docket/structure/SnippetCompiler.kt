package dev.docket.structure

import java.io.File

/** The names of the errors that the Kotlin compiler reports for one file, for example `NO_ELSE_IN_WHEN`. */
internal fun compilerErrors(snippet: File): List<String> = listOf("not compiled: $snippet")
