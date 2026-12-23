package io.fitplatform.backend.integration.garmin

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** One night as Garmin scored it, filed under the morning it ended. Seconds; [score] 0 to 100. */
data class GarminSleep(
    val day: LocalDate,
    val seconds: Int,
    val deep: Int? = null,
    val light: Int? = null,
    val rem: Int? = null,
    val awake: Int? = null,
    val score: Int? = null,
)

/** Garmin's heart rate variability for the night before [day], in milliseconds, and its status. */
data class GarminHrv(
    val day: LocalDate,
    val night: Int? = null,
    val week: Int? = null,
    /** BALANCED, UNBALANCED, LOW or POOR; null for Garmin's NONE and INVALID. */
    val status: String? = null,
    val balancedLow: Int? = null,
    val balancedHigh: Int? = null,
)

/** A day's resting heart rate and Body Battery (5 to 100): highest, lowest and latest. */
data class GarminDaySummary(
    val day: LocalDate,
    val restingHr: Int? = null,
    val bodyBatteryHigh: Int? = null,
    val bodyBatteryLow: Int? = null,
    val bodyBatteryLatest: Int? = null,
    val steps: Int? = null,
    val stepGoal: Int? = null,
    /** Garmin's average stress level, 0 to 100. */
    val stressAvg: Int? = null,
    /** The day's intensity minutes, as Garmin counted them, and the weekly goal it had that day. */
    val intensityModerate: Int? = null,
    val intensityVigorous: Int? = null,
    val intensityGoal: Int? = null,
)

/** Garmin's fitness age, the latest it had, and the age it compared it to. */
data class GarminFitnessAge(val fitnessAge: Double, val age: Int?)

/** The latest weight entered or measured on [day]. */
data class GarminWeight(val day: LocalDate, val kg: Double)

/** The heart rate zones Garmin uses, for [sport]: each zone's lowest beats per minute, zone 1 to zone 5. */
data class GarminZones(
    val sport: String,
    val method: String?,
    val maxHr: Int?,
    val restingHr: Int?,
    val thresholdHr: Int?,
    val floors: List<Int>,
)

/**
 * Garmin's daily health numbers, read with the Personal API key: sleep, HRV, resting heart rate, Body Battery,
 * weight, intensity minutes, heart rate zones and fitness age, from the requests on its Swagger page
 * (developer.garmin.com/gc-developer-program/personal/swagger-docs). Values are taken as Garmin sent them; one that is
 * missing, zero or out of range is left out, never guessed. When a value Garmin documents doesn't come, the log says
 * what came instead, by field names and never by values.
 */
@Component
class GarminHealthReader(private val client: GarminPersonalClient) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Nights from [from] to [to], at most 31 days. */
    fun sleep(userId: UUID, from: LocalDate, to: LocalDate): List<GarminSleep> {
        val list = list(client.json(userId, "/sleep-service/sleep/dailySleepSummariesByDate?startDate=$from&endDate=$to"), "sleep")
        val nights = list.mapNotNull { s ->
            val day = s.day("calendarDate") ?: return@mapNotNull null
            val seconds = s.int("sleepTimeSeconds", 1..86_400) ?: return@mapNotNull null
            val scores = s["sleepScores"] as? JsonObject
            GarminSleep(
                day, seconds,
                deep = s.int("deepSleepSeconds", 0..86_400), light = s.int("lightSleepSeconds", 0..86_400),
                rem = s.int("remSleepSeconds", 0..86_400), awake = s.int("awakeSleepSeconds", 0..86_400),
                score = (scores?.get("overall") as? JsonObject)?.int("value", 1..100),
            )
        }
        if (nights.isNotEmpty() && nights.all { it.score == null }) {
            val keys = list.firstNotNullOfOrNull { it["sleepScores"] as? JsonObject }?.keys?.sorted()
            if (keys != null) log.warn("Garmin's sleep had no overall score (score fields: {})", keys)
        }
        return nights
    }

    /** HRV from [from] to [to], at most 31 days. */
    fun hrv(userId: UUID, from: LocalDate, to: LocalDate): List<GarminHrv> {
        val body = client.json(userId, "/hrv-service/hrv/daily/$from/$to") ?: return emptyList()
        val list = list((body as? JsonObject)?.get("hrvSummaries") ?: body, "HRV")
        return list.mapNotNull { h ->
            val day = h.day("calendarDate") ?: return@mapNotNull null
            val baseline = h["baseline"] as? JsonObject
            GarminHrv(
                day,
                night = h.int("lastNightAvg", 1..500), week = h.int("weeklyAvg", 1..500),
                status = h.text("status")?.takeIf { it in HRV_STATUSES },
                balancedLow = baseline?.int("balancedLow", 1..500), balancedHigh = baseline?.int("balancedUpper", 1..500),
            ).takeIf { it.night != null || it.week != null }
        }
    }

    /** Resting heart rate, Body Battery, steps, stress and intensity minutes from [from] to [to], at most a year. */
    fun summaries(userId: UUID, from: LocalDate, to: LocalDate): List<GarminDaySummary> {
        val body = client.json(userId, "/usersummary-service/v2/dailysummaries?startDate=$from&endDate=$to") ?: return emptyList()
        val list = list((body as? JsonObject)?.get("data") ?: body, "daily summaries")
        return list.mapNotNull { d ->
            val day = d.day("calendarDate") ?: return@mapNotNull null
            val hr = d["heartRate"] as? JsonObject
            val battery = d["bodyBattery"] as? JsonObject
            val steps = ((d["movement"] as? JsonObject)?.get("steps")) as? JsonObject
            val intensity = d["intensityMinutes"] as? JsonObject
            GarminDaySummary(
                day,
                restingHr = hr?.int("restingValue", 25..150),
                bodyBatteryHigh = battery?.int("maxValue", 1..100),
                bodyBatteryLow = battery?.int("minValue", 1..100),
                bodyBatteryLatest = battery?.int("latestValue", 1..100),
                // No steps is a day the watch wasn't worn, not a day of rest: left out.
                steps = steps?.int("value", 1..200_000),
                stepGoal = steps?.int("goal", 1..200_000),
                // Garmin says -1 or -2 when it couldn't tell.
                stressAvg = (d["stress"] as? JsonObject)?.int("avgLevel", 0..100),
                intensityModerate = intensity?.int("moderate", 0..1_440),
                intensityVigorous = intensity?.int("vigorous", 0..1_440),
                intensityGoal = intensity?.int("goal", 1..10_000),
            ).takeIf {
                it.restingHr != null || it.bodyBatteryHigh != null || it.steps != null || it.stressAvg != null ||
                    it.intensityModerate != null || it.intensityVigorous != null
            }
        }
    }

    /** The latest weight of each day from [from] to [to] that has one. */
    fun weight(userId: UUID, from: LocalDate, to: LocalDate): List<GarminWeight> {
        val body = client.json(userId, "/weight-service/weight/range/$from/$to") as? JsonObject ?: return emptyList()
        val list = list(body["dailyWeightSummaries"], "weight")
        val found = list.mapNotNull { w ->
            val day = w.day("summaryDate") ?: return@mapNotNull null
            val latest = w["latestWeight"] as? JsonObject ?: return@mapNotNull null
            val raw = (latest["weight"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            // Documented in kilograms; 1,000 or more can only be grams, so that is read as grams.
            val kg = if (raw >= 1_000) raw / 1_000 else raw
            if (kg !in 20.0..400.0) return@mapNotNull null
            GarminWeight(day, (kg * 100).roundToInt() / 100.0)
        }
        if (found.isEmpty() && list.any { it["latestWeight"] is JsonObject }) {
            log.warn("Garmin's weight had no usable value (fields: {})", (list.first { it["latestWeight"] is JsonObject }["latestWeight"] as JsonObject).keys.sorted())
        }
        return found
    }

    /** Garmin's latest fitness age as of [day]; null when it has none, with Garmin's reason in the log. */
    fun fitnessAge(userId: UUID, day: LocalDate): GarminFitnessAge? {
        val body = client.json(userId, "/fitnessage-service/fitnessage/v2/$day") as? JsonObject ?: return null
        val value = (body["fitnessAge"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it in 5.0..120.0 }
        if (value == null) {
            body.text("invalidReason")?.let { log.info("Garmin has no fitness age: {}", it) }
            return null
        }
        return GarminFitnessAge((value * 10).roundToInt() / 10.0, body.int("chronologicalAge", 1..120))
    }

    /** The first day of the week in Garmin's settings, which its weekly intensity minutes count from. */
    fun weekStartsOn(userId: UUID): DayOfWeek? {
        val settings = client.json(userId, "/userprofile-service/userprofile/settings") as? JsonObject ?: return null
        val name = (settings["firstDayOfWeek"] as? JsonObject)?.text("dayName") ?: return null
        return DayOfWeek.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: null.also { log.warn("Garmin's first day of the week wasn't a day name") }
    }

    /** The zones for running if set, otherwise Garmin's default ones; null when it has none. */
    fun zones(userId: UUID): GarminZones? {
        val list = list(client.json(userId, "/biometric-service/heartRateZones/v2?generateDefaults=true"), "heart rate zones")
        val chosen = list.firstOrNull { it.text("sport") == "RUNNING" } ?: list.firstOrNull { it.text("sport") == "DEFAULT" } ?: return null
        val floors = (1..5).map { chosen.int("zone${it}Floor", 30..250) ?: return null.also { log.warn("Garmin's heart rate zones had no zone $it") } }
        if (floors.zipWithNext().any { (a, b) -> b <= a }) return null.also { log.warn("Garmin's heart rate zones didn't rise from zone to zone") }
        return GarminZones(
            sport = chosen.text("sport")!!,
            method = chosen.text("trainingMethod"),
            maxHr = chosen.int("maxHeartRateUsed", 100..250)?.takeIf { it > floors.last() },
            restingHr = chosen.int("restingHeartRateUsed", 25..150),
            thresholdHr = chosen.int("lactateThresholdHeartRateUsed", 80..240),
            floors = floors,
        )
    }

    private fun list(body: JsonElement?, what: String): List<JsonObject> = when (body) {
        null -> emptyList()
        is JsonArray -> body.filterIsInstance<JsonObject>()
        else -> throw GarminApiException(GarminApiException.Reason.UNAVAILABLE, "Garmin's $what wasn't a list")
    }

    private fun JsonObject.int(key: String, range: IntRange): Int? =
        (this[key] as? JsonPrimitive)?.doubleOrNull?.roundToInt()?.takeIf { it in range }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.day(key: String): LocalDate? = text(key)?.take(10)?.let {
        try {
            LocalDate.parse(it)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private companion object {
        val HRV_STATUSES = setOf("BALANCED", "UNBALANCED", "LOW", "POOR")
    }
}
