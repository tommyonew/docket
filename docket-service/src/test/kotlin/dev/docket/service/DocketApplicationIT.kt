package dev.docket.service

import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.api.v1.Reason.Kind
import dev.docket.api.v1.copy
import dev.docket.service.grpc.CREATE
import dev.docket.service.grpc.approveGarments
import dev.docket.service.grpc.approveTubes
import dev.docket.service.grpc.get
import dev.docket.service.store.ALEX
import dev.docket.service.store.CreateResult
import dev.docket.service.store.Database
import dev.docket.service.store.DatabaseIT
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.INVOICE
import dev.docket.service.store.RequestId
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.reflection.v1.ServerReflectionGrpc
import io.grpc.reflection.v1.ServerReflectionRequest
import io.grpc.reflection.v1.ServerReflectionResponse
import io.grpc.stub.StreamObserver
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle
import org.springframework.grpc.server.lifecycle.GrpcServerStartedEvent
import org.springframework.jdbc.core.simple.JdbcClient
import java.lang.reflect.Modifier
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** The service as it really starts, with an empty database of its own in the same container. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocketApplicationIT : DatabaseIT() {
    private lateinit var context: ConfigurableApplicationContext
    private lateinit var channel: ManagedChannel
    private val listening = mutableListOf<SocketAddress>()

    @BeforeAll
    fun start() {
        jdbc.sql("CREATE DATABASE started").update()
        context = runApplication<DocketApplication>(
            "--spring.datasource.url=" + Database.container.jdbcUrl.replace("/test?", "/started?"),
            "--spring.datasource.username=${Database.container.username}",
            "--spring.datasource.password=${Database.container.password}",
            "--spring.grpc.server.port=0",
            "--docket.tariff-folder=" + System.getProperty("docket.root") + "/tariff",
        ) {
            addListeners(
                object : ApplicationListener<GrpcServerStartedEvent> {
                    override fun onApplicationEvent(event: GrpcServerStartedEvent) {
                        listening += event.server.listenSockets
                    }
                },
            )
        }
        val port = context.getBean<GrpcServerLifecycle>().port
        channel = ManagedChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
    }

    @AfterAll
    fun stop() {
        if (::channel.isInitialized) channel.shutdownNow()
        if (::context.isInitialized) context.close()
    }

    @Test
    fun `Spring starts the service, makes the tables and stores a declaration`() {
        Modifier.isFinal(context.getBean<DocketApplication>().javaClass.modifiers) shouldBe false
        val store = context.getBean<DeclarationStore>()
        val draft = store.create(RequestId("r-1"), INVOICE, ALEX).shouldBeInstanceOf<CreateResult.Created>().draft
        store.find(draft.id) shouldBe draft
        count("declaration") shouldBe 0
    }

    @Test
    fun `Spring finds the service with coroutines, and it answers over the network`() {
        val service = DeclarationServiceCoroutineStub(channel)
        val answer = shouldThrow<StatusException> {
            runBlocking { service.getDeclaration(get(999)) }
        }
        answer.status.code shouldBe Status.Code.NOT_FOUND
    }

    @Test
    fun `an approval finds its code in the saved tariff files`() {
        val service = DeclarationServiceCoroutineStub(channel)
        val reply = runBlocking {
            val id = service.createDeclaration(CREATE.copy { requestId = "r-tariff" }).declarationId
            service.approveLine(approveTubes(id))
            service.approveLine(approveGarments(id))
        }
        // The amounts depend on the day, because the service has the real clock here.
        reply.stateCase shouldNotBe StateCase.DRAFT
        reply.needsBroker.reasonsList.map { it.kind } shouldNotContain Kind.CODE_NOT_FOUND
    }

    @Test
    fun `an error of the program ends as INTERNAL here too`() {
        val service = DeclarationServiceCoroutineStub(channel)
        val answer = shouldThrow<StatusException> {
            runBlocking {
                val id = service.createDeclaration(CREATE.copy { requestId = "r-broken" }).declarationId
                context.getBean<JdbcClient>().sql("UPDATE declaration SET invoice = '{}' WHERE id = $id").update()
                service.getDeclaration(get(id))
            }
        }
        answer.status.code shouldBe Status.Code.INTERNAL
    }

    @Test
    fun `only this computer can reach the service, because it has no sign-in`() {
        listening.map { it.shouldBeInstanceOf<InetSocketAddress>().address.isLoopbackAddress } shouldBe listOf(true)
    }

    @Test
    fun `grpcurl can ask which services there are`() {
        val question = ServerReflectionRequest.newBuilder().setListServices("").build()
        val answers = ArrayBlockingQueue<List<String>>(1)
        ServerReflectionGrpc.newStub(channel).serverReflectionInfo(
            object : StreamObserver<ServerReflectionResponse> {
                override fun onNext(value: ServerReflectionResponse) {
                    answers.put(value.listServicesResponse.serviceList.map { it.name })
                }

                override fun onError(error: Throwable) = answers.put(listOf(error.toString()))

                override fun onCompleted() = Unit
            },
        ).run {
            onNext(question)
            answers.poll(10, TimeUnit.SECONDS).shouldNotBeNull() shouldContain "docket.v1.DeclarationService"
            onCompleted()
        }
    }
}
