package dev.docket.service.work

import dev.docket.service.office.OfficeClient
import dev.docket.service.store.NoticeStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

@Configuration
class NoticeConfiguration {
    @Bean
    fun noticeReader(notices: NoticeStore, office: OfficeClient): NoticeReader = NoticeReader(notices, office)

    @Bean
    fun noticeTimer(reader: NoticeReader, @Value("\${docket.notices.tick}") tick: Duration): WorkTimer =
        WorkTimer("reading the notices", tick) { reader.readNew() }
}
