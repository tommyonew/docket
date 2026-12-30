package dev.docket.service.store

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.BeforeEach
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.support.JdbcTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.postgresql.PostgreSQLContainer

private const val MEMORY = 256L * 1024 * 1024

/** The real PostgreSQL, one container for the whole run. Testcontainers removes it afterwards. */
internal object Database {
    val container: PostgreSQLContainer = PostgreSQLContainer("postgres:16.16")
        .withCreateContainerCmdModifier { it.hostConfig?.withMemory(MEMORY) }
        .apply { start() }

    val dataSource = HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = container.jdbcUrl
            username = container.username
            password = container.password
            maximumPoolSize = 6
        },
    )

    init {
        Flyway.configure().dataSource(dataSource).load().migrate()
    }
}

/** Every test starts with empty tables. */
abstract class DatabaseIT {
    protected val jdbc = JdbcClient.create(Database.dataSource)
    protected val transactions = TransactionTemplate(JdbcTransactionManager(Database.dataSource))

    @BeforeEach
    fun emptyTables() {
        jdbc.sql("TRUNCATE declaration, history, send_order, notice").update()
        jdbc.sql("ALTER SEQUENCE declaration_id_seq RESTART").update()
        jdbc.sql("UPDATE notice_cursor SET last_seq = 0").update()
    }

    protected fun count(table: String): Int = jdbc.sql("SELECT count(*) FROM $table").query(Int::class.java).single()
}
