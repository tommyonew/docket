package dev.docket.service.store

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** The tables `notice` and `notice_cursor`. */
@Repository
class NoticeRows(private val jdbc: JdbcClient)
