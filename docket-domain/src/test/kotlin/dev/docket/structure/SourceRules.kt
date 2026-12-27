package dev.docket.structure

private const val MAX_LINES = 300

/** `double` and `floatOrNull` are how kotlinx.serialization reads a number. */
private val fractionNames = Regex(
    """\w*(Double|Float)(?![a-z])\w*|\b(double|float)(OrNull)?\b|\baverage\s*\(|\bMath\s*\.\s*random\b""",
)

/** Only `now(clock)` and calls on a clock that somebody passed in are fine. */
private val systemClocks = Regex(
    """\b(Clock|InstantSource)\s*\.\s*(system|tick|System)\w*""" +
        """|(?<![cC]lock)(\.|::)\s*(now|\w+Now)\b(?!\s*\(\s*[\w.]*[cC]lock\b)""" +
        """|\b(currentTimeMillis|nanoTime|measure(Nano|Time)\w*|TimeSource|Calendar|GregorianCalendar)\b""" +
        """|\bDate\(\)""",
)

/** Every time comes from the clock of the service, so that a test can move it. */
private val databaseClocks = Regex(
    """\b(now|timeofday)\s*\(|'(now|today|tomorrow|yesterday)'|\bcurrent_(date|time)|\blocaltime""" +
        """|\b(clock|statement|transaction)_timestamp\b""",
    RegexOption.IGNORE_CASE,
)

/** With blanks, so that every character keeps its place. */
private val SourceFile.withoutSqlComments: String
    get() = Regex("--.*").replace(text) { " ".repeat(it.value.length) }

private val url = Regex("""\b[a-z][a-z0-9+.-]*://""", RegexOption.IGNORE_CASE)

/** Two letters at the end can be a country. After one name, a few are more likely a column or a file. */
private val host = Regex(
    """\bwww\.""" +
        """|\b(([a-z0-9-]+\.)+(com|org|net|gov|edu|info|dev|app|cloud)""" +
        """|([a-z0-9-]+\.){2,}[a-z]{2}|[a-z0-9-]+\.(?!(id|at|no|md|sh)\b)[a-z]{2})(?!\.?[\w-])""" +
        """|\b(?!127\.0\.0\.1\b)\d{1,3}(\.\d{1,3}){3}\b""" +
        """|(?<![\w:])([0-9a-f]{1,4}:)+(:[0-9a-f]*|([0-9a-f]{1,4}:){6}[0-9a-f]{1,4})""",
    RegexOption.IGNORE_CASE,
)

/** From `fun main(` at the start of a line to the last line before the next declaration. */
private val mainFunction = Regex("""^(suspend )?fun main\(.*(\n([ })].*)?)*""", RegexOption.MULTILINE)

private val blocking = Regex("""^(?!import [\w.]+$).*\brunBlocking\b""", RegexOption.MULTILINE)

private class SourceRule(val message: String, val brokenLines: (SourceFile) -> List<Int>)

private val lengthRule = SourceRule("has more than $MAX_LINES lines", ::tooLong)

private val databaseClockRule = SourceRule("reads the clock of the database", ::databaseClock)

private val addressRule = SourceRule("has an internet address", ::internetAddress)

private val sqlRules = listOf(databaseClockRule, addressRule, lengthRule)

private val mainRules = listOf(
    // The other rules read Kotlin, so Java would pass them unread.
    SourceRule("is not Kotlin") { if (it.path.endsWith(".kt")) emptyList() else listOf(1) },
    SourceRule("forces a value with !!", ::forcedValue),
    SourceRule("uses GlobalScope", ::globalScope),
    SourceRule("uses runBlocking outside main", ::blockingOutsideMain),
    SourceRule("uses a binary fraction", ::binaryFraction),
    SourceRule("reads a system clock") { if (it.mayReadTheClock) emptyList() else systemClock(it) },
    addressRule,
    databaseClockRule,
    SourceRule("turns a row into a declaration") { if (it.mayReadRows) emptyList() else rowAsDeclaration(it) },
    lengthRule,
)

/** Every break of a rule of SPEC.md 7.4 in this file, as "path:line what is wrong". */
internal fun breaks(file: SourceFile): List<String> {
    val rules = when {
        file.isSql -> sqlRules
        file.isMain -> mainRules
        else -> listOf(lengthRule)
    }
    return rules.flatMap { rule -> rule.brokenLines(file).map { "${file.path}:$it ${rule.message}" } }
}

private val SourceFile.mayReadTheClock: Boolean
    get() = path.endsWith("Configuration.kt") && !path.startsWith("docket-domain/")

/** The way back from the database is for rows only. Everything else must use the moves of the states. */
private val SourceFile.mayReadRows: Boolean
    get() = "/dev/docket/service/store/" in path || path.endsWith("/dev/docket/domain/declaration/Snapshot.kt")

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
    (file.linesOf(fractionNames, file.code) + file.fractionLines).distinct().sorted()

internal fun systemClock(file: SourceFile): List<Int> = file.linesOf(systemClocks, file.code)

internal fun databaseClock(file: SourceFile): List<Int> =
    file.linesOf(databaseClocks, if (file.isSql) file.withoutSqlComments else file.strings)

internal fun rowAsDeclaration(file: SourceFile): List<Int> = file.linesOf(Regex("""\btoDeclaration\b"""), file.code)

internal fun internetAddress(file: SourceFile): List<Int> =
    (file.linesOf(url, file.text) + file.linesOf(host, if (file.isSql) file.text else file.strings)).distinct().sorted()

internal fun tooLong(file: SourceFile): List<Int> {
    val lines = file.text.removeSuffix("\n").lines().size
    return if (lines > MAX_LINES) listOf(lines) else emptyList()
}

private fun SourceFile.linesOf(pattern: Regex, part: String): List<Int> =
    pattern.findAll(part).map { lineAt(it.range.first) }.distinct().toList()
