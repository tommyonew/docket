package dev.docket.service.grpc

import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.service.store.DeclarationStore
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking

/** The service behind a real gRPC server and a real client, but without a network. */
internal class ServedInProcess(store: DeclarationStore) : AutoCloseable {
    private val name = InProcessServerBuilder.generateName()
    private val server = InProcessServerBuilder.forName(name)
        .addService(DeclarationGrpcService(store))
        .intercept(UnexpectedErrors())
        .build()
        .start()
    private val channel = InProcessChannelBuilder.forName(name).build()
    private val client = DeclarationServiceCoroutineStub(channel)

    fun <T> call(ask: suspend DeclarationServiceCoroutineStub.() -> T): T = runBlocking { client.ask() }

    /** The call must end with [code]. Gives the text for the caller. */
    fun <T> refused(code: Status.Code, ask: suspend DeclarationServiceCoroutineStub.() -> T): String {
        val status = shouldThrow<StatusException> { call(ask) }.status
        status.code shouldBe code
        return status.description.shouldNotBeNull()
    }

    override fun close() {
        channel.shutdownNow()
        server.shutdownNow()
    }
}
