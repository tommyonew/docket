package dev.docket.service.grpc

import io.grpc.ForwardingServerCall.SimpleForwardingServerCall
import io.grpc.Metadata
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.Status
import org.slf4j.LoggerFactory
import org.springframework.core.NestedRuntimeException
import org.springframework.grpc.server.GlobalServerInterceptor
import org.springframework.stereotype.Component
import java.sql.SQLException

private const val NO_SECOND_TRY = "an error of the program, so a second try will not help"
private const val MAX_CAUSES = 5

private val log = LoggerFactory.getLogger(UnexpectedErrors::class.java)

/**
 * An exception that nobody expected ends a call with `UNKNOWN`, and gRPC writes it nowhere. Here it gets a line in the
 * log, and the caller learns that a second try does not help.
 */
@Component
@GlobalServerInterceptor
class UnexpectedErrors : ServerInterceptor {
    override fun <Q, A> interceptCall(
        call: ServerCall<Q, A>,
        headers: Metadata,
        next: ServerCallHandler<Q, A>,
    ): ServerCall.Listener<Q> = next.startCall(Watched(call), headers)

    private class Watched<Q, A>(call: ServerCall<Q, A>) : SimpleForwardingServerCall<Q, A>(call) {
        override fun close(status: Status, trailers: Metadata) {
            val error = status.cause
            if (status.code != Status.Code.UNKNOWN || error == null) return super.close(status, trailers)
            log.error("{} failed: {}", methodDescriptor.bareMethodName, describe(error))
            super.close(Status.INTERNAL.withDescription(NO_SECOND_TRY), trailers)
        }
    }
}

/** The error of a database can quote the row that it refused, so of those only the name goes into the log. */
internal fun describe(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString(", caused by ") {
        if (it is NestedRuntimeException || it is SQLException) it.javaClass.name else it.toString()
    }
    val place = error.stackTrace.firstOrNull { it.className.startsWith("dev.docket.") }
    return if (place == null) causes else "$causes, at $place"
}
