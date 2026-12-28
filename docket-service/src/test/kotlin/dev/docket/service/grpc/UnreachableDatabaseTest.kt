package dev.docket.service.grpc

import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.TARIFF
import io.grpc.Status.Code
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.jdbc.support.JdbcTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock

/** UNAVAILABLE. Nothing listens on port 1, so no Docker is needed. */
class UnreachableDatabaseTest {
    private val nowhere = DriverManagerDataSource("jdbc:postgresql://127.0.0.1:1/docket", "docket", "docket")
    private val jdbc = JdbcClient.create(nowhere)
    private val transactions = TransactionTemplate(JdbcTransactionManager(nowhere))
    private val service = ServedInProcess(
        DeclarationStore(DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, TARIFF, Clock.systemUTC()),
    )

    @AfterEach
    fun stop() = service.close()

    @Test
    fun `every call says that the same request can be sent again`() {
        val again = "Send the same request again"
        service.refused(Code.UNAVAILABLE) { createDeclaration(CREATE) } shouldContain again
        service.refused(Code.UNAVAILABLE) { approveLine(approveTubes(1)) } shouldContain again
        service.refused(Code.UNAVAILABLE) { fileDeclaration(file(1)) } shouldContain again
        service.refused(Code.UNAVAILABLE) { getDeclaration(get(1)) } shouldContain again
        service.refused(Code.UNAVAILABLE) { explainDeclaration(get(1)) } shouldContain again
    }
}
