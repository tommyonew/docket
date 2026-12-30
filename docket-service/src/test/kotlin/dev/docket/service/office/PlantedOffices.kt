package dev.docket.service.office

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

internal val THIS_COMPUTER: InetAddress = InetAddress.getByName("127.0.0.1")

/** Takes one request and never ends its answer, of which it sends only [start]. */
internal class HangingOffice(start: String) : AutoCloseable {
    private val server = ServerSocket(0, 1, THIS_COMPUTER)
    val url = "http://127.0.0.1:${server.localPort}"
    val reached = CountDownLatch(1)

    /** Open when the client has closed the connection. */
    val connectionEnded = CountDownLatch(1)

    init {
        // The thread keeps the connection as long as the client does. Without it the garbage collector closes it.
        thread(isDaemon = true) {
            server.accept().use { connection ->
                connection.getInputStream().read()
                reached.countDown()
                connection.getOutputStream().write(start.toByteArray())
                runCatching { connection.getInputStream().readAllBytes() }
                connectionEnded.countDown()
            }
        }
    }

    override fun close() = server.close()
}

/** Answers every question with the status [toQuestion] and every sending with [toSending]. */
internal class FixedOffice(toQuestion: Int, toSending: Int) : AutoCloseable {
    /** GET for a question and POST for a sending, in the order in which they came. */
    val requests = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress(THIS_COMPUTER, 0), 0)
    val url = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { exchange ->
            exchange.use {
                requests += it.requestMethod
                it.sendResponseHeaders(if (it.requestMethod == "GET") toQuestion else toSending, -1)
            }
        }
        server.start()
    }

    override fun close() = server.stop(0)
}
