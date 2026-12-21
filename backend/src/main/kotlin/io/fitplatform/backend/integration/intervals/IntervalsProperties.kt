package io.fitplatform.backend.integration.intervals

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * intervals.icu (docs/06-your-part.md, item 2d). Nothing to set on the server: each person gives their own key in the
 * app. The server's token encryption key is needed to keep it.
 */
@ConfigurationProperties("fitplatform.intervals")
data class IntervalsProperties(
    val baseUrl: String = "https://intervals.icu",
    /** Look for changed workouts every minute. Tests turn this off and call it themselves. */
    val syncSchedule: Boolean = true,
)
