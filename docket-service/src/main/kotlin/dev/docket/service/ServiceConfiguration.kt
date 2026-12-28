package dev.docket.service

import dev.docket.domain.tariff.Tariff
import dev.docket.service.tariff.TariffReader
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Path
import java.time.Clock

@Configuration
class ServiceConfiguration {
    /** The only place that reads the clock of the system. Everything else gets this one, so a test can move it. */
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun tariff(@Value("\${docket.tariff-folder}") folder: String): Tariff = TariffReader(Path.of(folder))
}
