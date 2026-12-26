package dev.docket.service.tariff

import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import dev.docket.domain.tariff.TariffSource
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readText

/**
 * Finds a commodity code in the folder of saved tariff files.
 *
 * A file that breaks a rule is an exception and not a reason for a person, because then the installation is broken.
 */
class TariffReader(private val folder: Path) : Tariff {
    init {
        require(folder.isDirectory()) { "there is no folder $folder with tariff files" }
    }

    override fun find(code: CommodityCode): TariffEntry? {
        val file = folder.resolve("${code.digits}.json")
        if (!file.exists()) return null
        try {
            val saved = Json.decodeFromString<SavedTariff>(file.readText())
            require(saved.code == code.digits) { "it is about the code ${saved.code}" }
            return saved.toEntry()
        } catch (broken: IllegalArgumentException) {
            throw IllegalArgumentException("$file cannot be used: ${broken.message}", broken)
        }
    }
}

private fun SavedTariff.toEntry() = TariffEntry(
    code = CommodityCode(code),
    description = description,
    // Trap T8: the address of a commodity also answers for a heading.
    declarable = type == "commodity" && declarable,
    measures = measures.map { it.toMeasure(areas) },
    source = TariffSource(source.url, day(source.fetchedOn), source.sha256),
)

/** A day as 2026-12-26. */
internal fun day(text: String): LocalDate = try {
    LocalDate.parse(text)
} catch (wrong: DateTimeParseException) {
    throw IllegalArgumentException("'$text' is not a day like 2026-12-26", wrong)
}
