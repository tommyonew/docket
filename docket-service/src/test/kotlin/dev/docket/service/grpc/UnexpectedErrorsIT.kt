package dev.docket.service.grpc

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationServiceGrpc
import dev.docket.api.v1.GetDeclarationRequest
import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.StoreIT
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.ServerCall
import io.grpc.Status
import io.grpc.Status.Code
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.util.concurrent.CancellationException

/** Remembers how it ended. */
private class EndedCall : ServerCall<GetDeclarationRequest, DeclarationReply>() {
    val ends = mutableListOf<Status>()

    override fun request(numMessages: Int) = Unit
    override fun sendHeaders(headers: Metadata) = Unit
    override fun sendMessage(message: DeclarationReply) = Unit
    override fun isCancelled(): Boolean = false
    override fun getMethodDescriptor(): MethodDescriptor<GetDeclarationRequest, DeclarationReply> =
        DeclarationServiceGrpc.getGetDeclarationMethod()

    override fun close(status: Status, trailers: Metadata) {
        ends += status
    }
}

/** INTERNAL: an error of the program, which a second try does not repair. */
class UnexpectedErrorsIT : StoreIT() {
    private val service = ServedInProcess(store)
    private val logger = LoggerFactory.getLogger(UnexpectedErrors::class.java) as Logger
    private val written = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun listen() {
        written.start()
        logger.addAppender(written)
    }

    @AfterEach
    fun stop() {
        logger.detachAppender(written)
        service.close()
        jdbc.sql("ALTER TABLE declaration DROP CONSTRAINT IF EXISTS planted").update()
    }

    private fun onlyLine(): String = written.list.shouldHaveSize(1).single().also { it.throwableProxy shouldBe null }
        .formattedMessage

    @Test
    fun `a row that the database refuses is no reason to try again, and no stored value gets out`() {
        jdbc.sql("ALTER TABLE declaration ADD CONSTRAINT planted CHECK (request_id <> 'r-1')").update()
        val text = service.refused(Code.INTERNAL) { createDeclaration(CREATE) }
        text shouldBe "an error of the program, so a second try will not help"
        val line = onlyLine()
        line shouldContain "CreateDeclaration failed: org.springframework.dao.DataIntegrityViolationException"
        line shouldContain "dev.docket.service.store.DeclarationRows"
        listOf("INV-7", "r-1", "aluminium").forEach { line shouldNotContain it }
        count("declaration") shouldBe 0
    }

    @Test
    fun `a row that cannot be read is named in the log`() {
        service.call { createDeclaration(CREATE) }
        jdbc.sql("UPDATE declaration SET invoice = '{\"secret\": 1}'").update()
        service.refused(Code.INTERNAL) { getDeclaration(get(1)) } shouldNotContain "declaration"
        onlyLine() shouldContain "GetDeclaration failed: java.lang.IllegalStateException: "
        onlyLine() shouldContain "the column invoice of declaration 1 cannot be read"
        onlyLine() shouldNotContain "secret"
    }

    @Test
    fun `a broken tariff file is not the mistake of the caller, and the log names it in one line`() {
        service.call { createDeclaration(CREATE) }
        service.call { approveLine(approveGarments(1)) }
        whileAssessing = { throw IllegalArgumentException("7612100000.json cannot be used: no\nJSON\r\n at all") }
        service.refused(Code.INTERNAL) { approveLine(approveTubes(1)) } shouldNotContain "7612100000"
        onlyLine() shouldContain "ApproveLine failed: java.lang.IllegalArgumentException: 7612100000.json"
        onlyLine() shouldContain "cannot be used: no JSON at all, at dev.docket."
        version(DeclarationId(1)) shouldBe 2
    }

    /** gRPC ends a call with this status when the caller goes away while the store works. */
    @Test
    fun `a call that the caller ended keeps its status and is not logged`() {
        val gone = Status.CANCELLED.withCause(CancellationException("Cancellation received from client"))
        val call = EndedCall()
        UnexpectedErrors().interceptCall(call, Metadata()) { watched, _ ->
            watched.close(gone, Metadata())
            object : ServerCall.Listener<GetDeclarationRequest>() {}
        }
        call.ends shouldBe listOf(gone)
        written.list shouldHaveSize 0
    }

    @Test
    fun `an answer that the program meant is not logged`() {
        service.refused(Code.NOT_FOUND) { getDeclaration(get(1)) }
        service.refused(Code.INVALID_ARGUMENT) { getDeclaration(get(0)) }
        written.list shouldHaveSize 0
    }
}
