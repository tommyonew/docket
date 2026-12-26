package dev.docket.structure

/** One Kotlin file. The path starts at the root of the repository. */
internal class SourceFile(val path: String, val text: String)

internal fun projectFiles(): List<SourceFile> = emptyList()
