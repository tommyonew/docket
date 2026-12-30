package dev.docket.office

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Clock

private const val THIS_COMPUTER = "127.0.0.1"
private const val ONE_DECLARATION = "/declarations/"
private const val AFTER = "after="
private const val NO_BODY = -1L

/** The fake customs office. It listens on this computer only. With [port] 0 it takes any free one. */
class OfficeServer(port: Int, clock: Clock, faults: Faults, watcher: Watcher = Watcher { _, _ -> }) : AutoCloseable {
    private val office = Office(clock, faults, watcher)
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName(THIS_COMPUTER), port), 0)
    val address: InetSocketAddress get() = server.address

    init {
        // Without an executor, one thread answers all requests, one after the other. The office relies on that.
        server.createContext("/") { exchange -> answerOrShow(exchange) }
        server.start()
    }

    override fun close() = server.stop(0)

    private fun answerOrShow(exchange: HttpExchange) {
        try {
            office.catchUp()
            answer(exchange)
        } catch (e: RuntimeException) {
            // The server of Java closes the connection and says nothing, so it would look like a lost request.
            e.printStackTrace()
            throw e
        }
    }

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val isGet = exchange.requestMethod == "GET"
        when {
            exchange.requestMethod == "POST" && path == "/declarations" -> receive(exchange)
            isGet && path == "/books" -> exchange.answer(200, Json.encodeToString(office.books))
            isGet && path == "/notices" -> sendNotices(exchange)
            isGet && path.startsWith(ONE_DECLARATION) -> sendEntry(exchange, path.removePrefix(ONE_DECLARATION))
            else -> exchange.answer(404)
        }
    }

    private fun receive(exchange: HttpExchange) {
        val filing = filingIn(exchange) ?: return exchange.answer(400)
        when (val fault = office.faultOfNextAttempt(filing.lrn)) {
            null -> exchange.answer(if (office.store(filing)) 202 else 409)

            // Closed without an answer, the client sees a broken connection.
            SendFault.LostRequest -> exchange.close()

            SendFault.LostAnswer -> {
                office.store(filing)
                exchange.close()
            }

            is SendFault.Slow -> office.later(fault.by) {
                office.store(filing)
                exchange.close()
            }

            SendFault.Failure -> exchange.answer(500)

            SendFault.FailureAfterStoring -> {
                office.store(filing)
                exchange.answer(500)
            }
        }
    }

    private fun filingIn(exchange: HttpExchange): Filing? = try {
        val body = exchange.requestBody.use { it.readBytes() }
        Json.decodeFromString<Filing>(body.decodeToString(throwOnInvalidSequence = true))
    } catch (_: CharacterCodingException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private fun sendEntry(exchange: HttpExchange, lrn: String) {
        val entry = office.find(lrn) ?: return exchange.answer(404)
        exchange.answer(200, Json.encodeToString(entry))
    }

    private fun sendNotices(exchange: HttpExchange) {
        val after = exchange.requestURI.query?.takeIf { it.startsWith(AFTER) }?.removePrefix(AFTER)
        val seq = after?.toLongOrNull() ?: return exchange.answer(400)
        exchange.answer(200, Json.encodeToString(office.notices(seq)))
    }

    private fun HttpExchange.answer(status: Int) = use { sendResponseHeaders(status, NO_BODY) }

    private fun HttpExchange.answer(status: Int, json: String) = use {
        val body = json.encodeToByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(status, body.size.toLong())
        responseBody.write(body)
    }
}
