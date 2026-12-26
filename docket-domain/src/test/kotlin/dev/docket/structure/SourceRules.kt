package dev.docket.structure

private const val MAX_LINES = 300

private val javaTime =
    "Instant|LocalDate|LocalDateTime|LocalTime|OffsetDateTime|OffsetTime|ZonedDateTime|Year|YearMonth|MonthDay"

private val systemClocks = Regex(
    """\bClock\s*\.\s*(system\w*|tick\w*|System)\b""" +
        """|\b($javaTime)\s*(\.|::)\s*now\b(?!\s*\(\s*\w*[cC]lock\s*\))""" +
        """|\bSystem\s*(\.|::)\s*(currentTimeMillis|nanoTime)\b""" +
        """|\bmeasure(Nano|Timed?)\w*|\bTimeSource\s*\.\s*Monotonic\b|\bDate\(\)""",
)

private val url = Regex("""\bhttps?://""", RegexOption.IGNORE_CASE)

private val host = Regex(
    """\bwww\.|\b([a-z0-9-]+\.)+(uk|com|org|net|io|eu|gov)\b(?!\.\w)|\b(?!127\.0\.0\.1\b)\d{1,3}(\.\d{1,3}){3}\b""",
    RegexOption.IGNORE_CASE,
)

/** From `fun main(` at the start of a line to the last line before the next declaration. */
private val mainFunction = Regex("""^(suspend )?fun main\(.*(\n([ })].*)?)*""", RegexOption.MULTILINE)

private val blocking = Regex("""^(?!import [\w.]+$).*\brunBlocking\b""", RegexOption.MULTILINE)

/** Every break of a rule of SPEC.md 7.4 in this file, as "path:line what is wrong". */
internal fun breaks(file: SourceFile): List<String> {
    val found = if (file.isMain) mainBreaks(file) else emptyMap()
    return (found + ("has more than $MAX_LINES lines" to tooLong(file)))
        .flatMap { (what, lines) -> lines.map { "${file.path}:$it $what" } }
}

private fun mainBreaks(file: SourceFile): Map<String, List<Int>> = mapOf(
    "forces a value with !!" to forcedValue(file),
    "uses GlobalScope" to globalScope(file),
    "uses runBlocking outside main" to blockingOutsideMain(file),
    "uses a binary fraction" to binaryFraction(file),
    "reads a system clock" to if (file.path.endsWith("Configuration.kt")) emptyList() else systemClock(file),
    "has an internet address" to internetAddress(file),
)

internal fun forcedValue(file: SourceFile): List<Int> = file.linesOf(Regex("!!"), file.code)

internal fun globalScope(file: SourceFile): List<Int> = file.linesOf(Regex("""\bGlobalScope\b"""), file.code)

internal fun blockingOutsideMain(file: SourceFile): List<Int> {
    val allowed = mainFunction.findAll(file.code).map { it.range }.toList()
    return blocking.findAll(file.code)
        .filter { call -> allowed.none { call.range.first in it } }
        .map { file.lineAt(it.range.first) }
        .toList()
}

internal fun binaryFraction(file: SourceFile): List<Int> =
    (file.linesOf(Regex("""\b(to)?(Double|Float)(Array)?\b"""), file.code) + file.fractionLines).distinct().sorted()

internal fun systemClock(file: SourceFile): List<Int> = file.linesOf(systemClocks, file.code)

internal fun internetAddress(file: SourceFile): List<Int> =
    (file.linesOf(url, file.text) + file.linesOf(host, file.strings)).distinct().sorted()

internal fun tooLong(file: SourceFile): List<Int> {
    val lines = file.text.removeSuffix("\n").lines().size
    return if (lines > MAX_LINES) listOf(lines) else emptyList()
}

private fun SourceFile.linesOf(pattern: Regex, part: String): List<Int> =
    pattern.findAll(part).map { lineAt(it.range.first) }.distinct().toList()
