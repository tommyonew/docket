package dev.docket.service.grpc

import dev.docket.service.describe
import io.grpc.ForwardingServerCall.SimpleForwardingServerCall
import io.grpc.Metadata
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.Status
import org.slf4j.LoggerFactory
import org.springframework.grpc.server.GlobalServerInterceptor
import org.springframework.stereotype.Component

private const val NO_SECOND_TRY = "an error of the program, so a second try will not help"

private val log = LoggerFactory.getLogger(UnexpectedErrors::class.java)

/**
 * An exception that nobody expected ends a call with `UNKNOWN`, and gRPC writes it nowhere. Here it gets a line in the
 * log, and the caller learns that a second try does not help.
 */
@Component
@GlobalServerInterceptor
class UnexpectedErrors : ServerInterceptor {
    override fun <ReqT, RespT> interceptCall(
        call: ServerCall<ReqT, RespT>,
        headers: Metadata,
        next: ServerCallHandler<ReqT, RespT>,
    ): ServerCall.Listener<ReqT> = next.startCall(Watched(call), headers)

    private class Watched<ReqT, RespT>(call: ServerCall<ReqT, RespT>) :
        SimpleForwardingServerCall<ReqT, RespT>(call) {
        override fun close(status: Status, trailers: Metadata) {
            val error = status.cause
            if (status.code != Status.Code.UNKNOWN || error == null) return super.close(status, trailers)
            log.error("{} failed: {}", methodDescriptor.bareMethodName, describe(error))
            super.close(Status.INTERNAL.withDescription(NO_SECOND_TRY), trailers)
        }
    }
}
