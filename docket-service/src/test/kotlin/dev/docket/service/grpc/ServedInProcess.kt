package dev.docket.service.grpc

import com.zaxxer.hikari.HikariDataSource
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.NoticeRows
import dev.docket.service.store.PersonStore
import dev.docket.service.store.SendOrderRows
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.springframework.jdbc.core.simple.JdbcClient

/** For the tests that never ask for the list. It has no database. */
private val NO_LIST = JdbcClient.create(HikariDataSource()).let {
    PersonStore(DeclarationRows(it), SendOrderRows(it), NoticeRows(it))
}

/** The service behind a real gRPC server and a real client, but without a network. */
internal class ServedInProcess(store: DeclarationStore, forPerson: PersonStore = NO_LIST) : AutoCloseable {
    private val name = InProcessServerBuilder.generateName()
    private val server = InProcessServerBuilder.forName(name)
        .addService(DeclarationGrpcService(store, forPerson))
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
