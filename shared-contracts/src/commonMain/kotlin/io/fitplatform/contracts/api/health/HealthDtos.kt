package io.fitplatform.contracts.api.health

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * One day as Apple Health or Health Connect has it, measured by whatever the person wears; null where it has nothing.
 * A night belongs to the morning it ends. Seconds; [hrv] in milliseconds.
 */
@Serializable
data class HealthDayDto(
    val day: LocalDate,
    val sleepSeconds: Int? = null,
    val deepSeconds: Int? = null,
    val lightSeconds: Int? = null,
    val remSeconds: Int? = null,
    val awakeSeconds: Int? = null,
    val hrv: Int? = null,
    val restingHr: Int? = null,
    val steps: Int? = null,
    val weightKg: Double? = null,
)

/** An activity another watch or app recorded. [id]: the health app's, so it comes in once. */
@Serializable
data class HealthActivityDto(
    val id: String,
    val sport: Sport,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val utcOffsetS: Int? = null,
    val durationS: Int,
    val distanceM: Double? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val name: String? = null,
    /** What recorded it, as the health app names it. */
    val device: String? = null,
)

/** `PUT /me/health`. A day replaces the one there was. */
@Serializable
data class HealthRequest(val days: List<HealthDayDto> = emptyList(), val activities: List<HealthActivityDto> = emptyList()) {
    companion object {
        const val MOST_DAYS = 40
        const val MOST_ACTIVITIES = 200
    }
}

/** How many activities were new. */
@Serializable
data class HealthResultDto(val added: Int)
