package dev.docket.service.tariff

import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.Tariff
import dev.docket.domain.tariff.TariffEntry
import java.nio.file.Path

/** Finds a commodity code in the folder of saved tariff files. */
class TariffReader(private val folder: Path) : Tariff {
    override fun find(code: CommodityCode): TariffEntry? = TODO("read ${code.digits} from $folder")
}
