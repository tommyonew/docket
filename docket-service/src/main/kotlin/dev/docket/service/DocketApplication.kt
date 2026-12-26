package dev.docket.service

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class DocketApplication

fun main(args: Array<String>) {
    runApplication<DocketApplication>(*args)
}
