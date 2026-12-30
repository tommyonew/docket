package dev.docket.service.office

import dev.docket.domain.declaration.Lrn
import kotlinx.coroutines.future.await
import kotlinx.coroutines.time.withTimeoutOrNull
import java.io.IOException
import java.net.ConnectException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration

private val SHORTEST_TIMEOUT = Duration.ofSeconds(1)
private const val NO_PAGE = "the office sent something that is no list of new notices"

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

sealed interface NoticesResult {
    /** At most 100, in the order in which the office sent them. */
    data class Page(val notices: List<NewNotice>) : NoticesResult

    data class Unclear(val problem: String) : NoticesResult
}

/** Talks to the customs office. It gives up after [timeout], and a request that is cancelled ends at once. */
class OfficeClient(private val address: OfficeAddress, private val timeout: Duration) {
    init {
        require(timeout >= SHORTEST_TIMEOUT) { "a client that gives up after $timeout would hardly get an answer" }
    }

    private val http = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        // The settings of the computer could name a proxy, and that would be another computer.
        .proxy(HttpClient.Builder.NO_PROXY)
        .build()

    suspend fun ask(lrn: Lrn): AskResult {
        val answer = answerTo(request("/declarations/${lrn.text}").GET())
        return when (answer.status) {
            200 -> AskResult.Found
            404 -> AskResult.NeverHeardOfIt
            else -> AskResult.Unclear(answer.text)
        }
    }

    /** [body] goes out as it is. After a 409 the office has this LRN already, and an LRN has only one declaration. */
    suspend fun send(body: StoredMessage): SendResult {
        val request = request("/declarations").header("Content-Type", "application/json")
        val answer = answerTo(request.POST(BodyPublishers.ofString(body.json)))
        return when (answer.status) {
            202, 409 -> SendResult.Received
            400 -> SendResult.NotReadable
            else -> SendResult.Unclear(answer.text)
        }
    }

    /** The notices with a higher number than [seq]. */
    suspend fun noticesAfter(seq: Long): NoticesResult {
        val answer = answerTo(request("/notices?after=$seq").GET())
        if (answer.status != 200) return NoticesResult.Unclear(answer.text)
        return readPage(answer.body, seq)?.let(NoticesResult::Page) ?: NoticesResult.Unclear(NO_PAGE)
    }

    private fun request(path: String) = HttpRequest.newBuilder(address.uri.resolve(path))

    /** Without a [status] there was no answer. */
    private class Answer(val status: Int?, val text: String, val body: String)

    private fun noAnswer(why: String) = Answer(status = null, why, body = "")

    private suspend fun answerTo(request: HttpRequest.Builder): Answer = try {
        // The timeout of the Java client ends with the headers, and this one also covers the rest of the answer.
        when (val response = withTimeoutOrNull(timeout) { responseTo(request.build()) }) {
            null -> noAnswer("no answer within ${timeout.toSeconds()} s")
            else -> Answer(response.statusCode(), "the office answered ${response.statusCode()}", response.body())
        }
    } catch (_: ConnectException) {
        noAnswer("the office cannot be reached")
    } catch (_: IOException) {
        noAnswer("the connection broke before an answer came")
    }

    private suspend fun responseTo(request: HttpRequest): HttpResponse<String> {
        val answer = http.sendAsync(request, BodyHandlers.ofString())
        return try {
            // A cancelled await() ends its future with cancel(false), which leaves the connection open. Here that is
            // only the second future, so the first one can still be cancelled in the way that closes the connection.
            answer.thenApply { it }.await()
        } finally {
            answer.cancel(true)
        }
    }
}
