package dev.docket.service.grpc

import dev.docket.service.store.DeclarationRows
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.SendOrderRows
import dev.docket.service.store.TARIFF
import io.grpc.Status.Code
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.transaction.support.TransactionOperations
import java.sql.Connection
import java.time.Clock

/** Fails with the exception that a wrong value of a request has too. */
private object BrokenDatabase : DriverManagerDataSource() {
    override fun getConnection(): Connection = throw IllegalArgumentException("planted")
}

/** The store has only values that were checked, so its errors are never the mistake of the caller. */
class BrokenStoreTest {
    private val jdbc = JdbcClient.create(BrokenDatabase)
    private val transactions = TransactionOperations.withoutTransaction()
    private val service = ServedInProcess(
        DeclarationStore(DeclarationRows(jdbc), SendOrderRows(jdbc), transactions, TARIFF, Clock.systemUTC()),
    )

    @AfterEach
    fun stop() = service.close()

    @Test
    fun `no call answers INVALID_ARGUMENT for an error of the store`() {
        val text = "an error of the program, so a second try will not help"
        service.refused(Code.INTERNAL) { createDeclaration(CREATE) } shouldBe text
        service.refused(Code.INTERNAL) { approveLine(approveTubes(1)) } shouldBe text
        service.refused(Code.INTERNAL) { fileDeclaration(file(1)) } shouldBe text
        service.refused(Code.INTERNAL) { getDeclaration(get(1)) } shouldBe text
        service.refused(Code.INTERNAL) { explainDeclaration(get(1)) } shouldBe text
    }
}
