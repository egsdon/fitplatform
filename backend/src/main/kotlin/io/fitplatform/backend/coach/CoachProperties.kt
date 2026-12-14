package io.fitplatform.backend.coach

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("fitplatform.coach")
data class CoachProperties(
    /** Reviews one person may ask for in 24 hours: each costs model calls. */
    val reviewsPerDay: Int = 5,
    /** Tries per review: the first answer, then answers told what was wrong with the last. */
    val attempts: Int = 2,
    val maxOutputTokens: Int = 4000,
)
