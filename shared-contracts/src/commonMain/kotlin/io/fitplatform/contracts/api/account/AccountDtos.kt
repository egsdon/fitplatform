package io.fitplatform.contracts.api.account

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.RecordsDto
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.push.ExportedPushDeviceDto
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlin.time.Instant

/** Who is signed in. [phone] is as you typed it: the app only shows it back to you. */
@Serializable
data class AccountDto(
    val email: String,
    val phone: String? = null,
    @Serializable(with = IsoInstantSerializer::class) val createdAt: Instant,
    /** The [Terms] you agreed to last; 0 for none. */
    val termsVersion: Int = 0,
    /** Null until one is chosen. */
    val username: String? = null,
)

/** What can be changed of the account itself. A null or blank [phone] takes it away; a null [username] leaves it as it is. */
@Serializable
data class UpdateAccountRequest(val phone: String? = null, val username: String? = null)

/** The other devices are signed out; the one whose [refreshToken] this is stays signed in. */
@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String, val refreshToken: String? = null)

/** Deleting the account asks for the password again, so a phone left unlocked can't do it. */
@Serializable
data class DeleteAccountRequest(val password: String)

/**
 * `account.json`, at the top of the export ZIP: everything about you except each activity's own data, which is in
 * `activities/` (one JSON file and, if there was one, the original file you imported). Values are as stored: each
 * says where it came from (measured, calculated, entered by you) where the app's screens do.
 */
@Serializable
data class AccountExportDto(
    val format: Int = FORMAT,
    val exportedAt: Instant,
    val account: ExportedAccountDto,
    val profile: ProfileDto? = null,
    val records: RecordsDto,
    /** Every plan, drafts included, with its weeks and their workouts. */
    val plans: List<PlanDto>,
    /** Workouts you put on the calendar yourself, outside a plan. */
    val workouts: List<ScheduledWorkoutDto>,
    val coachProposals: List<CoachProposalDto>,
    /** Days off you took from your plans. */
    val planBreaks: List<PlanBreakDto> = emptyList(),
    /** Each request to the coach's language model: what it was sent about you, and what it answered. */
    val coachModelCalls: List<ExportedModelCallDto>,
    /** The activities, oldest first, and their files in this ZIP. */
    val activities: List<ExportedActivityFilesDto>,
    /** Connections to other services, such as Garmin: their status, never their tokens. */
    val integrations: List<IntegrationDto> = emptyList(),
    /** Phones that receive the app's silent pushes: which platform, and when; never their push addresses. */
    val pushDevices: List<ExportedPushDeviceDto> = emptyList(),
    /** Garmin's own VO2max for running (ml/kg/min), on the days Garmin sent one. */
    val garminVo2max: List<ExportedVo2maxDto> = emptyList(),
    /** Garmin's predicted race times, as you copied them from your watch. */
    val garminPredictions: List<GarminPredictionDto> = emptyList(),
    /** Your running shoes; each activity names the one it was done in. */
    val shoes: List<ShoeDto> = emptyList(),
    val gym: List<GymSessionDto> = emptyList(),
    /** Garmin's sleep, HRV, resting heart rate, Body Battery and weight, a day at a time, as Garmin sent them. */
    val garminHealth: List<ExportedHealthDayDto> = emptyList(),
    /** The days from Apple Health or Health Connect. */
    val phoneHealth: List<HealthDayDto> = emptyList(),
    /** Garmin's heart rate zones, as last sent. */
    val garminHrZones: ExportedHrZonesDto? = null,
    /** Garmin's fitness age and the first day of its week, as last sent. */
    val garminFitness: ExportedFitnessDto? = null,
    /** The cities you ran to, or are on the way to. */
    val journeys: List<JourneyDto> = emptyList(),
    /** Letters to yourself on race day, by plan, with their words, opened or not. */
    val letters: Map<String, LetterDto> = emptyMap(),
    /** Whether other runners in your town see the streets you hold. */
    val sharesStreets: Boolean = false,
    val social: ExportedSocialDto = ExportedSocialDto(),
) {
    companion object {
        const val FORMAT = 1
        const val ACCOUNT_FILE = "account.json"
        const val PHOTO_FILE = "photo.jpg"
        const val README_FILE = "README.txt"
        const val ACTIVITIES_FOLDER = "activities"
        const val MEDIA_TYPE = "application/zip"
    }
}

/** One day of Garmin's health data. Seconds; HRV in milliseconds; scores and Body Battery 0 to 100. */
@Serializable
data class ExportedHealthDayDto(
    val on: LocalDate,
    val sleepSeconds: Int? = null,
    val deepSeconds: Int? = null,
    val lightSeconds: Int? = null,
    val remSeconds: Int? = null,
    val awakeSeconds: Int? = null,
    val sleepScore: Int? = null,
    val hrvNight: Int? = null,
    val hrvWeek: Int? = null,
    val hrvStatus: String? = null,
    val hrvBalancedLow: Int? = null,
    val hrvBalancedHigh: Int? = null,
    val restingHr: Int? = null,
    val bodyBatteryHigh: Int? = null,
    val bodyBatteryLow: Int? = null,
    val bodyBatteryLatest: Int? = null,
    val weightKg: Double? = null,
    val steps: Int? = null,
    val stepGoal: Int? = null,
    val stressAvg: Int? = null,
    val intensityModerate: Int? = null,
    val intensityVigorous: Int? = null,
    val intensityGoal: Int? = null,
)

/** [weekStartsOn] is a day's English name, MONDAY to SUNDAY. */
@Serializable
data class ExportedFitnessDto(val fitnessAge: Double? = null, val age: Int? = null, val weekStartsOn: String? = null)

/** [floors] are the lowest beats per minute of zones 1 to 5. */
@Serializable
data class ExportedHrZonesDto(val sport: String, val method: String? = null, val maxHr: Int? = null, val restingHr: Int? = null, val thresholdHr: Int? = null, val floors: List<Int>)

@Serializable
data class ExportedVo2maxDto(val on: LocalDate, val value: Int, val precise: Double? = null)

@Serializable
data class ExportedAccountDto(val id: String, val email: String, val createdAt: Instant, val phone: String? = null, /** Path in the ZIP of your profile picture. */ val photo: String? = null, val username: String? = null)

@Serializable
data class ExportedActivityFilesDto(
    val id: String,
    val startAt: Instant,
    val name: String,
    /** Path in the ZIP of its [ExportedActivityDto]. */
    val data: String,
    /** Path in the ZIP of the file it was imported from, as it was uploaded. */
    val original: String? = null,
    val originalFileName: String? = null,
)

/** `activities/<date>_<id>.json`: the activity as its page shows it, and every recorded sample. */
@Serializable
data class ExportedActivityDto(
    /**
     * "Garmin Forerunner 965" (or "Garmin") for an activity recorded on a Garmin device or sent by Garmin; null otherwise.
     * Garmin's brand guidelines ask that it stay with the data wherever the data goes.
     */
    val attribution: String? = null,
    val activity: ActivityDetailDto,
    val cadenceUnit: CadenceUnit? = null,
    /** Every sample, time-aligned with [StreamMetric.TIME_OFFSET]; null where the device recorded nothing. */
    val streams: Map<StreamMetric, List<Double?>>,
)

@Serializable
data class ExportedModelCallDto(
    val createdAt: Instant,
    val purpose: String,
    val model: String,
    val promptVersion: String,
    val attempt: Int,
    val outcome: String,
    val request: JsonElement,
    val response: String? = null,
)

/** What you did with others: friends by name, your own words, and what you started. */
@Serializable
data class ExportedSocialDto(
    val friends: List<String> = emptyList(),
    val crew: String? = null,
    val comments: List<String> = emptyList(),
    val blocked: List<String> = emptyList(),
    val segments: List<String> = emptyList(),
    val bets: List<String> = emptyList(),
    /** The Mondays of the weeks. */
    val treasuresFound: List<String> = emptyList(),
    val plus: String? = null,
    /** The birthdays of friends you wished a happy one: name and day. */
    val birthdayWishes: List<String> = emptyList(),
    val follows: List<String> = emptyList(),
    val followers: List<String> = emptyList(),
    /** Who sees your runs: EVERYONE, FOLLOWERS or ME. */
    val runsSeenBy: String? = null,
    /** Who may follow you. */
    val followedBy: String? = null,
    val findable: Boolean = false,
    val photoShown: Boolean = false,
    /** What was won in which season. */
    val seasonAwards: List<String> = emptyList(),
    /** The run whoever has your safety link sees, if any. */
    val safetyLink: String? = null,
    /** When the app stopped by itself, and the kind of error. */
    val crashes: List<String> = emptyList(),
)
