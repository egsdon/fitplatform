package io.streethold.backend

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class StreetholdApplication

fun main(args: Array<String>) {
    runApplication<StreetholdApplication>(*args)
}
