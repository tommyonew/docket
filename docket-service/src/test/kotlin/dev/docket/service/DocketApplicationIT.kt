package dev.docket.service

import dev.docket.service.store.ALEX
import dev.docket.service.store.CreateResult
import dev.docket.service.store.Database
import dev.docket.service.store.DatabaseIT
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.INVOICE
import dev.docket.service.store.RequestId
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import java.lang.reflect.Modifier

/** The service as it really starts, with an empty database of its own in the same container. */
class DocketApplicationIT : DatabaseIT() {
    @Test
    fun `Spring starts the service, makes the tables and stores a declaration`() {
        jdbc.sql("CREATE DATABASE started").update()
        val settings = arrayOf(
            "--spring.datasource.url=" + Database.container.jdbcUrl.replace("/test?", "/started?"),
            "--spring.datasource.username=${Database.container.username}",
            "--spring.datasource.password=${Database.container.password}",
            "--docket.tariff-folder=" + System.getProperty("docket.root") + "/tariff",
        )
        runApplication<DocketApplication>(*settings).use { context ->
            Modifier.isFinal(context.getBean<DocketApplication>().javaClass.modifiers) shouldBe false
            val store = context.getBean<DeclarationStore>()
            val draft = store.create(RequestId("r-1"), INVOICE, ALEX).shouldBeInstanceOf<CreateResult.Created>().draft
            store.find(draft.id) shouldBe draft
        }
        count("declaration") shouldBe 0
    }
}
