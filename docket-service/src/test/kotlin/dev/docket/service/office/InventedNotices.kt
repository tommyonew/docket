package dev.docket.service.office

import dev.docket.service.store.MRN
import dev.docket.service.store.PROBLEMS
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull

internal const val AT = "2026-12-28T03:00:00Z"

/** A notice in the words of the office. */
internal fun noticeJson(
    seq: Long,
    kind: String,
    lrn: String = "DK000000000001",
    id: String = "n-$seq",
    mrn: String? = MRN.text.takeUnless { kind == "REFUSED" },
): String {
    val problems = if (kind == "REFUSED") PROBLEMS.joinToString { "\"$it\"" } else ""
    val mrnJson = mrn?.let { "\"$it\"" }
    return """{ "seq": $seq, "noticeId": "$id", "lrn": "$lrn", "kind": "$kind", "mrn": $mrnJson, "at": "$AT",
        "problems": [$problems] }"""
}

internal fun newNotice(json: String): NewNotice =
    readPage("[$json]", after = 0).shouldNotBeNull().shouldHaveSize(1).single()
