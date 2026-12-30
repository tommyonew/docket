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
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.config.BeanDefinitionCustomizer
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.support.GenericApplicationContext
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle
import org.springframework.jdbc.core.simple.JdbcClient
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.function.Supplier

/** `make demo` */
suspend fun main() {
    (LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger).level = Level.ERROR
    println("PostgreSQL, the fake customs office and the service are starting. Everything in this story is invented.")
    println("It plays on December 28, 2026, two days after the tariff was saved.")
    playDemo("demo", QUIET, ::println)
}

/** Nothing but the lines that [ServiceLog] puts into the story. */
private val QUIET = listOf(
    "--spring.main.banner-mode=off",
    "--logging.level.root=ERROR",
    "--logging.level.dev.docket.service.store=INFO",
)

/** Always the same day, two days after the tariff was saved. On a later one the amounts and the MRN could be others. */
private val START = Instant.parse("2026-12-28T10:00:00Z")

/** The whole service, with another day, an empty database and an office that loses its first answer. */
internal suspend fun playDemo(database: String, settings: List<String>, tell: (String) -> Unit): DeclarationReply {
    val officeClock = TestClock(START)
    val office = InventedOffice(officeClock) { lrn, incident -> tell("      office  | $lrn: ${incident.text}") }
    office.faults.ofSending = { _, attempt -> if (attempt == 1) SendFault.LostAnswer else null }
    return office.use {
        JdbcClient.create(Database.dataSource).sql("CREATE DATABASE $database").update()
        start(database, office.url, settings).use { context ->
            val port = context.getBean<GrpcServerLifecycle>().port
            val channel = ManagedChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
            try {
                ServiceLog(tell).use { log ->
                    Story(DeclarationServiceCoroutineStub(channel), office, officeClock, log, tell).play()
                }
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
    ) {
        addInitializers(
            ApplicationContextInitializer<GenericApplicationContext> { context ->
                val clock = Clock.offset(Clock.systemUTC(), Duration.between(Instant.now(), START))
                val instead = BeanDefinitionCustomizer { it.isPrimary = true }
                context.registerBean("clockOfTheStory", Clock::class.java, Supplier { clock }, instead)
            },
        )
    }
