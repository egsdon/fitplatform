package io.fitplatform.backend

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class FitPlatformApplication

fun main(args: Array<String>) {
    runApplication<FitPlatformApplication>(*args)
}
