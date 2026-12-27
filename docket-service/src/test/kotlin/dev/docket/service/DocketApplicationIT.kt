package dev.docket.service

import dev.docket.service.store.Database
import dev.docket.service.store.DatabaseIT
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import org.springframework.jdbc.core.simple.JdbcClient
import java.lang.reflect.Modifier

/** The service as it really starts, with an empty database of its own in the same container. */
class DocketApplicationIT : DatabaseIT() {
    @Test
    fun `Spring starts the service, and Flyway makes the tables`() {
        jdbc.sql("CREATE DATABASE started").update()
        val settings = arrayOf(
            "--spring.datasource.url=" + Database.container.jdbcUrl.replace("/test?", "/started?"),
            "--spring.datasource.username=${Database.container.username}",
            "--spring.datasource.password=${Database.container.password}",
        )
        runApplication<DocketApplication>(*settings).use { context ->
            Modifier.isFinal(context.getBean<DocketApplication>().javaClass.modifiers) shouldBe false
            val tables = "SELECT count(*) FROM pg_tables WHERE tablename = 'declaration'"
            context.getBean<JdbcClient>().sql(tables).query(Int::class.java).single() shouldBe 1
        }
    }
}
