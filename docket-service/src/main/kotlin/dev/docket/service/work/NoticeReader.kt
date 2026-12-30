package dev.docket.service.work

import dev.docket.service.office.OfficeClient
import dev.docket.service.store.NoticeStore

/** Fetches what the office says about the filed declarations, and moves them on (SPEC.md 5.4). */
class NoticeReader(private val notices: NoticeStore, private val office: OfficeClient) {
    /** Stores everything that is new, and applies everything that waits. */
    suspend fun readNew(): Unit = TODO("$notices $office")
}
