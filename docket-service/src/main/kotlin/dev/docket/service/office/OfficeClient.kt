package dev.docket.service.office

import dev.docket.domain.declaration.Lrn
import java.time.Duration

/** Does the office have this LRN? */
sealed interface AskResult {
    data object Found : AskResult

    data object NeverHeardOfIt : AskResult

    /** Nobody knows. [problem] says why, for the log and for a person. */
    data class Unclear(val problem: String) : AskResult
}

sealed interface SendResult {
    /** The office has it now, or it had it before. */
    data object Received : SendResult

    /** The office cannot read it, so the same body would be refused again. */
    data object NotReadable : SendResult

    /** The office may have it or not. [problem] says why nobody knows. */
    data class Unclear(val problem: String) : SendResult
}

/** Talks to the customs office. */
class OfficeClient(private val address: OfficeAddress, private val timeout: Duration) {
    suspend fun ask(lrn: Lrn): AskResult = TODO("$address $timeout $lrn")

    suspend fun send(body: String): SendResult = TODO(body)
}
