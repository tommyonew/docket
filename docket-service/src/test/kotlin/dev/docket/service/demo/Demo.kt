package dev.docket.service.demo

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.office.SendFault
import dev.docket.service.DocketApplication
import dev.docket.service.office.InventedOffice
import dev.docket.service.store.Database
import dev.docket.service.store.TestClock
import io.grpc.ManagedChannelBuilder
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle
import org.springframework.jdbc.core.simple.JdbcClient
import java.time.Instant

/** `make demo` */
fun main() {
    (LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger).level = Level.ERROR
    println("PostgreSQL, the fake customs office and the service are starting. Everything in this story is invented.")
    runBlocking { playDemo("demo", LOG_IN_THE_STORY, ::println) }
}

/** The log goes between the lines of the story, so that everybody sees what the service does by itself. */
private val LOG_IN_THE_STORY = listOf(
    "--spring.main.banner-mode=off",
    "--logging.level.root=WARN",
    "--logging.level.dev.docket.service.store=INFO",
    "--logging.pattern.console=      service | %msg%n",
)

/** The whole service as it really starts, with an empty database and an office that loses its first answer. */
internal suspend fun playDemo(database: String, settings: List<String>, tell: (String) -> Unit): DeclarationReply {
    val officeClock = TestClock(Instant.now())
    val office = InventedOffice(officeClock) { lrn, incident -> tell("      office  | $lrn: ${incident.text}") }
    office.faults.ofSending = { _, attempt -> if (attempt == 1) SendFault.LostAnswer else null }
    return office.use {
        JdbcClient.create(Database.dataSource).sql("CREATE DATABASE $database").update()
        start(database, office.url, settings).use { context ->
            val port = context.getBean<GrpcServerLifecycle>().port
            val channel = ManagedChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
            try {
                Story(DeclarationServiceCoroutineStub(channel), office, officeClock, tell).play()
            } finally {
                channel.shutdownNow()
            }
        }
    }
}

private fun start(database: String, officeUrl: String, settings: List<String>): ConfigurableApplicationContext =
    runApplication<DocketApplication>(
        "--spring.datasource.url=" + Database.container.jdbcUrl.replace("/test?", "/$database?"),
        "--spring.datasource.username=${Database.container.username}",
        "--spring.datasource.password=${Database.container.password}",
        "--spring.grpc.server.port=0",
        "--docket.tariff-folder=" + System.getProperty("docket.root") + "/tariff",
        "--docket.office.url=$officeUrl",
        *settings.toTypedArray(),
    )
