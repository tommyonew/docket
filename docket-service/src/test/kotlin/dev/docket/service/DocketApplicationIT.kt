package dev.docket.service

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.api.v1.Reason.Kind
import dev.docket.api.v1.copy
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.newDraft
import dev.docket.service.grpc.CREATE
import dev.docket.service.grpc.approveGarments
import dev.docket.service.grpc.approveTubes
import dev.docket.service.grpc.get
import dev.docket.service.office.InventedOffice
import dev.docket.service.office.officeMessage
import dev.docket.service.store.ALEX
import dev.docket.service.store.CreateResult
import dev.docket.service.store.Database
import dev.docket.service.store.DatabaseIT
import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.EachState
import dev.docket.service.store.INVOICE
import dev.docket.service.store.NOW
import dev.docket.service.store.NoticeStore
import dev.docket.service.store.RequestId
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.Stored
import dev.docket.service.store.TestClock
import dev.docket.service.store.text
import dev.docket.service.store.timeOrNull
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
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.slf4j.LoggerFactory
import org.springframework.beans.BeansException
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle
import org.springframework.grpc.server.lifecycle.GrpcServerStartedEvent
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.support.TransactionOperations
import java.lang.reflect.Modifier
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The service as it really starts, with an empty database of its own in the same container. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocketApplicationIT : DatabaseIT() {
    private lateinit var context: ConfigurableApplicationContext
    private lateinit var channel: ManagedChannel
    private val listening = mutableListOf<SocketAddress>()
    private val officeClock = TestClock(NOW)
    private val office = InventedOffice(officeClock)

    @BeforeAll
    fun start() {
        jdbc.sql("CREATE DATABASE started").update()
        office.faults.ofSending = { lrn, _ ->
            arrivals += arrivalOf(lrn)
            null
        }
        context = startWith(office.url)
        val port = context.getBean<GrpcServerLifecycle>().port
        channel = ManagedChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
    }

    private fun startWith(officeUrl: String): ConfigurableApplicationContext = runApplication<DocketApplication>(
        "--spring.datasource.url=" + Database.container.jdbcUrl.replace("/test?", "/started?"),
        "--spring.datasource.username=${Database.container.username}",
        "--spring.datasource.password=${Database.container.password}",
        "--spring.grpc.server.port=0",
        "--docket.tariff-folder=" + System.getProperty("docket.root") + "/tariff",
        "--docket.office.url=$officeUrl",
    ) {
        addListeners(
            object : ApplicationListener<GrpcServerStartedEvent> {
                override fun onApplicationEvent(event: GrpcServerStartedEvent) {
                    listening += event.server.listenSockets
                }
            },
        )
    }

    @AfterAll
    fun stop() {
        if (::channel.isInitialized) channel.shutdownNow()
        if (::context.isInitialized) context.close()
        office.close()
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

    /** Past the approval, because the amounts of today depend on the saved tariff files. */
    private fun file(request: String): Filing {
        val rows = context.getBean<DeclarationRows>()
        return context.getBean<TransactionOperations>().execute {
            val states = EachState(rows.nextId())
            rows.insert(newDraft(states.draft.id, INVOICE), RequestId(request), ALEX, NOW)
            rows.update(Stored(states.draft, version = 1), states.filing, ALEX, NOW)
            context.getBean<SendOrderRows>().insert(states.filing, NOW)
            states.filing
        }
    }

    /** What the database says at the moment when an order reaches the office. */
    private class Arrival(val lrn: String, val firstSentAt: Instant, val lease: Duration, val leasedOrders: Int)

    private val arrivals = LinkedBlockingQueue<Arrival>()

    private fun nextArrival(): Arrival = arrivals.poll(10, TimeUnit.SECONDS).shouldNotBeNull()

    private fun arrivalOf(lrn: String): Arrival {
        val leased = context.getBean<JdbcClient>()
            .sql("SELECT lrn, first_sent_at, leased_until FROM send_order WHERE leased_until IS NOT NULL")
            .query { row, _ ->
                Triple(row.text("lrn"), row.timeOrNull("first_sent_at"), row.timeOrNull("leased_until"))
            }.list()
        val (_, firstSentAt, leasedUntil) = leased.single { it.first == lrn }
        return Arrival(lrn, firstSentAt.shouldNotBeNull(), Duration.between(firstSentAt, leasedUntil), leased.size)
    }

    @Test
    fun `a filed declaration goes to the office by itself`() {
        val filing = file("r-filed")
        nextArrival().lrn shouldBe filing.lrn.text
        office.books().filter { it == officeMessage(filing.lrn.text) }.size shouldBe 1
    }

    @Test
    fun `the notices of the office move a filed declaration by themselves`() {
        val lines = LinkedBlockingQueue<String>()
        val logger = LoggerFactory.getLogger(NoticeStore::class.java) as Logger
        val appender = object : AppenderBase<ILoggingEvent>() {
            override fun append(event: ILoggingEvent) {
                lines += event.formattedMessage
            }
        }
        appender.start()
        logger.addAppender(appender)
        try {
            val filing = file("r-noticed")
            nextArrival().lrn shouldBe filing.lrn.text
            // The office answers one request after the other, so it has stored the declaration when this one is answered.
            office.books()
            officeClock.time += Duration.ofMinutes(2)
            val about = "declaration ${filing.id.value} is now "
            val states = generateSequence { lines.poll(10, TimeUnit.SECONDS) }.filter { it.startsWith(about) }.take(2)
            states.map { it.removePrefix(about).substringBefore(" ") }.toList() shouldBe listOf("ACCEPTED", "RELEASED")
        } finally {
            logger.detachAppender(appender)
        }
    }

    @Test
    fun `the running service works with the settings for the lease, the orders at once and the pause`() {
        context.getBean<TransactionOperations>().executeWithoutResult { (1..5).forEach { file("r-many-$it") } }
        val five = List(5) { nextArrival() }
        five.map { it.lease }.distinct() shouldBe listOf(Duration.ofSeconds(30))
        five.first().leasedOrders shouldBe 4
        // One that is filed while the worker is still busy goes at once, so not every one has to wait for the pause.
        val pauses = generateSequence(five.last()) {
            file("r-pause-${it.lrn}")
            nextArrival()
        }.zipWithNext { one, next -> Duration.between(one.firstSentAt, next.firstSentAt) }
        pauses.take(10).any { it >= Duration.ofMillis(900) } shouldBe true
    }

    @Test
    fun `the settings for filing are those of the spec`() {
        val names = listOf("office.timeout", "filing.tick", "filing.at-once", "filing.lease", "notices.tick")
        names.map { context.environment.getProperty("docket.$it") } shouldBe listOf("5s", "1s", "4", "30s", "1s")
    }

    @Test
    fun `the service does not start when the office is on another computer`() {
        val error = shouldThrow<BeansException> { startWith("http://customs.example:9191").close() }
        generateSequence<Throwable>(error) { it.cause }.last().message shouldContain "the office must be on 127.0.0.1"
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
