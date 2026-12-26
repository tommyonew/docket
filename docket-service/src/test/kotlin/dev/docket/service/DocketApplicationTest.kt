package dev.docket.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.getBean
import org.springframework.boot.runApplication
import java.lang.reflect.Modifier

class DocketApplicationTest {
    @Test
    fun `Spring starts the service with classes that it can extend`() {
        runApplication<DocketApplication>().use { context ->
            Modifier.isFinal(context.getBean<DocketApplication>().javaClass.modifiers) shouldBe false
        }
    }
}
