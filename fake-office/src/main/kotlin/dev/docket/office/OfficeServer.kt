package dev.docket.office

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Clock

private const val THIS_COMPUTER = "127.0.0.1"

/** The fake customs office. It listens on this computer only. With [port] 0 it takes any free one. */
class OfficeServer(port: Int, private val clock: Clock, private val faults: Faults) : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName(THIS_COMPUTER), port), 0)
    val address: InetSocketAddress get() = server.address

    init {
        server.createContext("/") { exchange -> answer(exchange) }
        server.start()
    }

    private fun answer(exchange: HttpExchange) {
        exchange.sendResponseHeaders(501, -1)
        exchange.close()
    }

    override fun close() = server.stop(0)
}
