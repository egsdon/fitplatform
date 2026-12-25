package io.fitplatform.backend.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler

/**
 * The scheduler Spring Boot brings along with virtual threads runs every job with a fixed delay on one single thread. The
 * weather's download takes minutes, and Garmin and intervals.icu waited for it.
 */
@Configuration
class ScheduleConfig {
    /** One thread for each job that can take long (the weather, Garmin, intervals.icu), and one for the short ones. */
    @Bean
    fun taskScheduler() = ThreadPoolTaskScheduler().apply {
        poolSize = 4
        setThreadNamePrefix("scheduled-")
    }
}
