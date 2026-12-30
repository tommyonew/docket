package dev.docket.service.work

import dev.docket.service.describe
import dev.docket.service.office.NewNotice
import dev.docket.service.office.NoticeId
import dev.docket.service.office.NoticesResult
import dev.docket.service.office.OfficeClient
import dev.docket.service.store.ApplyResult
import dev.docket.service.store.NoticeStore
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger(NoticeReader::class.java)

/**
 * Fetches what the office says about the filed declarations, and moves them on (SPEC.md 5.4). It stores first and
 * applies later, so a notice that cannot be applied is neither lost nor in the way of the next one.
 */
class NoticeReader(private val notices: NoticeStore, private val office: OfficeClient) {
    /** What the log says already. It changes when the office goes away or comes back, and rounds never overlap. */
    @Volatile
    private var knownProblem: String? = null

    /** Stores everything that is new, and applies everything that waits. */
    suspend fun readNew() {
        val cursor = withContext(Dispatchers.IO) { notices.cursor() }
        pagesAfter(cursor).collect { page -> withContext(Dispatchers.IO) { notices.collect(page) } }
        val waiting = withContext(Dispatchers.IO) { notices.waiting() }
        waiting.forEach { ofOneDeclaration ->
            // One declaration that fails does not stop the others.
            supervisorScope { launch(logFailure(ofOneDeclaration)) { applyAll(ofOneDeclaration) } }
        }
    }

    /** The next page is fetched only when the one before is stored. It ends when the office has nothing more to say. */
    private fun pagesAfter(cursor: Long): Flow<List<NewNotice>> = flow {
        // It moves with every page.
        var last = cursor
        while (true) {
            val page = when (val answer = office.noticesAfter(last)) {
                is NoticesResult.Page -> answer.notices.also { report(last, problem = null) }
                is NoticesResult.Unclear -> return@flow report(last, answer.problem)
            }
            last = page.maxOfOrNull { it.seq } ?: return@flow
            emit(page)
        }
    }

    /** A move can be what an earlier notice waited for, so after one all of them are tried again. */
    private suspend fun applyAll(ids: List<NoticeId>) = withContext(Dispatchers.IO) {
        do {
            val results = ids.map(notices::apply)
        } while (results.any { it is ApplyResult.Moved })
    }

    private fun report(cursor: Long, problem: String?) {
        if (problem == knownProblem) return
        knownProblem = problem
        if (problem == null) {
            log.info("the notices can be read again")
        } else {
            log.warn("the notices after {} cannot be read: {}", cursor, problem)
        }
    }
}

/** They still wait, so the next round tries them again. */
private fun logFailure(ids: List<NoticeId>) = CoroutineExceptionHandler { _, error ->
    log.error("the notices {} cannot be applied: {}", ids.joinToString { it.text }, describe(error))
}
