package dev.docket.service.proof

import dev.docket.domain.tariff.Tariff

/** Compares what the tables say with what the books say. Every finding is one line for a person. */
internal class Audit(private val evidence: Evidence, private val tariff: Tariff) {
    fun findings(): List<Finding> = TODO("$evidence $tariff")
}
