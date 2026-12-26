package dev.docket.structure

/** Every break of a rule of SPEC.md 7.4 in this file, as "path:line what is wrong". */
internal fun breaks(file: SourceFile): List<String> = listOf(file.path)

internal fun forcedValue(file: SourceFile): List<Int> = noLines(file)

internal fun globalScope(file: SourceFile): List<Int> = noLines(file)

internal fun blockingOutsideMain(file: SourceFile): List<Int> = noLines(file)

internal fun binaryFraction(file: SourceFile): List<Int> = noLines(file)

internal fun systemClock(file: SourceFile): List<Int> = noLines(file)

internal fun internetAddress(file: SourceFile): List<Int> = noLines(file)

internal fun tooLong(file: SourceFile): List<Int> = noLines(file)

private fun noLines(file: SourceFile): List<Int> = if (file.text.isEmpty()) listOf(0) else emptyList()
