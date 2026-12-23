package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.training.HrZones
import io.fitplatform.backend.common.toOffsetDateTime
import java.sql.ResultSet
import java.sql.Types
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Instant
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** One day of Garmin's health numbers as kept here (V16__garmin_health.sql); null where Garmin had none. */
data class GarminHealthDay(
    val day: LocalDate,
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
) {
    /** The day's intensity minutes as Garmin adds them up: a vigorous minute counts twice. */
    val intensityMinutes: Int? get() = if (intensityModerate == null && intensityVigorous == null) null else (intensityModerate ?: 0) + 2 * (intensityVigorous ?: 0)
}

/** What Garmin last said of fitness age and of its week (V19__garmin_numbers.sql); null where it hasn't. */
data class GarminFitness(val fitnessAge: Double? = null, val age: Int? = null, val weekStartsOn: DayOfWeek? = null)

/** The kinds of health data, each asked for and filled in on its own. */
enum class GarminHealthKind(val fromColumn: String) { SLEEP("sleep_from"), HRV("hrv_from"), SUMMARY("summary_from"), WEIGHT("weight_from") }

@Repository
class GarminHealthRepository(private val jdbc: JdbcClient) {

    fun saveSleep(userId: UUID, nights: List<GarminSleep>, now: Instant) = nights.forEach { s ->
        upsert(
            userId, s.day, now,
            "sleep_seconds" to s.seconds, "deep_seconds" to s.deep, "light_seconds" to s.light, "rem_seconds" to s.rem,
            "awake_seconds" to s.awake, "sleep_score" to s.score,
        )
    }

    fun saveHrv(userId: UUID, days: List<GarminHrv>, now: Instant) = days.forEach { h ->
        upsert(
            userId, h.day, now,
            "hrv_night" to h.night, "hrv_week" to h.week, "hrv_status" to h.status,
            "hrv_balanced_low" to h.balancedLow, "hrv_balanced_high" to h.balancedHigh,
        )
    }

    fun saveSummaries(userId: UUID, days: List<GarminDaySummary>, now: Instant) = days.forEach { d ->
        upsert(
            userId, d.day, now,
            "resting_hr" to d.restingHr, "body_battery_high" to d.bodyBatteryHigh, "body_battery_low" to d.bodyBatteryLow,
            "body_battery_latest" to d.bodyBatteryLatest, "steps" to d.steps, "step_goal" to d.stepGoal, "stress_avg" to d.stressAvg,
            "intensity_moderate" to d.intensityModerate, "intensity_vigorous" to d.intensityVigorous, "intensity_goal" to d.intensityGoal,
        )
    }

    fun saveWeights(userId: UUID, weights: List<GarminWeight>, now: Instant) = weights.forEach { w ->
        upsert(userId, w.day, now, "weight_kg" to w.kg)
    }

    /** Writes the given columns of one day, as Garmin sent them now; the other kinds' columns stay as they were. */
    private fun upsert(userId: UUID, day: LocalDate, now: Instant, vararg values: Pair<String, Any?>) {
        val columns = values.map { it.first }
        jdbc.sql(
            """
            insert into garmin_health_day (user_id, day, ${columns.joinToString()}, updated_at)
            values (:u, :day, ${columns.joinToString { ":$it" }}, :now)
            on conflict (user_id, day) do update set ${columns.joinToString { "$it = excluded.$it" }}, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("day", day).param("now", now.toOffsetDateTime())
            .let { spec ->
                values.fold(spec) { s, (column, value) ->
                    when (value) {
                        null -> s.param(column, null, if (column == "hrv_status") Types.VARCHAR else if (column == "weight_kg") Types.NUMERIC else Types.INTEGER)
                        else -> s.param(column, value)
                    }
                }
            }.update()
    }

    /** Garmin's days from [from] to [to], oldest first. */
    fun days(userId: UUID, from: LocalDate, to: LocalDate): List<GarminHealthDay> =
        jdbc.sql("select * from garmin_health_day where user_id = :u and day between :from and :to order by day")
            .param("u", userId).param("from", from).param("to", to).query { rs, _ -> rs.toDay() }.list()

    fun any(userId: UUID): Boolean = jdbc.sql("select exists (select 1 from garmin_health_day where user_id = :u)").param("u", userId).query(Boolean::class.java).single()

    /** The newest day with a weight, and that weight. */
    fun newestWeight(userId: UUID): GarminWeight? =
        jdbc.sql("select day, weight_kg from garmin_health_day where user_id = :u and weight_kg is not null order by day desc limit 1")
            .param("u", userId).query { rs, _ -> GarminWeight(rs.getObject(1, LocalDate::class.java), rs.getBigDecimal(2).toDouble()) }
            .optional().orElse(null)

    /** The earliest day [kind] has been asked about; null before the first time. */
    fun askedFrom(userId: UUID, kind: GarminHealthKind): LocalDate? =
        jdbc.sql("select ${kind.fromColumn} from garmin_health_sync where user_id = :u").param("u", userId)
            .query { rs, _ -> rs.getObject(1, LocalDate::class.java) }.list().firstOrNull()

    fun saveAskedFrom(userId: UUID, kind: GarminHealthKind, day: LocalDate, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_health_sync (user_id, ${kind.fromColumn}, updated_at) values (:u, :day, :now)
            on conflict (user_id) do update set ${kind.fromColumn} = excluded.${kind.fromColumn}, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("day", day).param("now", now.toOffsetDateTime()).update()
    }

    fun weightAppliedOn(userId: UUID): LocalDate? =
        jdbc.sql("select weight_applied_on from garmin_health_sync where user_id = :u").param("u", userId)
            .query { rs, _ -> rs.getObject(1, LocalDate::class.java) }.list().firstOrNull()

    fun saveWeightAppliedOn(userId: UUID, day: LocalDate, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_health_sync (user_id, weight_applied_on, updated_at) values (:u, :day, :now)
            on conflict (user_id) do update set weight_applied_on = excluded.weight_applied_on, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("day", day).param("now", now.toOffsetDateTime()).update()
    }

    fun fitness(userId: UUID): GarminFitness? =
        jdbc.sql("select fitness_age, age, week_starts_on from garmin_fitness where user_id = :u").param("u", userId)
            .query { rs, _ -> GarminFitness(rs.getBigDecimal("fitness_age")?.toDouble(), rs.int("age"), rs.int("week_starts_on")?.let(DayOfWeek::of)) }
            .optional().orElse(null)

    fun saveFitnessAge(userId: UUID, f: GarminFitnessAge, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_fitness (user_id, fitness_age, age, updated_at) values (:u, :fa, :age, :now)
            on conflict (user_id) do update set fitness_age = excluded.fitness_age, age = excluded.age, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("fa", f.fitnessAge).param("age", f.age, Types.INTEGER).param("now", now.toOffsetDateTime()).update()
    }

    fun saveWeekStartsOn(userId: UUID, day: DayOfWeek, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_fitness (user_id, week_starts_on, updated_at) values (:u, :d, :now)
            on conflict (user_id) do update set week_starts_on = excluded.week_starts_on, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("d", day.value).param("now", now.toOffsetDateTime()).update()
    }

    /** Garmin's zones as workouts use them; null before Garmin sent any. */
    fun hrZones(userId: UUID): HrZones? = zones(userId)?.let { HrZones(it.floors, it.maxHr) }

    fun zones(userId: UUID): GarminZones? =
        jdbc.sql("select * from garmin_hr_zones where user_id = :u").param("u", userId)
            .query { rs, _ ->
                GarminZones(
                    sport = rs.getString("sport"), method = rs.getString("method"),
                    maxHr = rs.int("max_hr"), restingHr = rs.int("resting_hr"), thresholdHr = rs.int("threshold_hr"),
                    floors = (1..5).map { rs.getInt("zone${it}_floor") },
                )
            }.optional().orElse(null)

    fun saveZones(userId: UUID, z: GarminZones, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_hr_zones (user_id, sport, method, max_hr, resting_hr, threshold_hr,
                zone1_floor, zone2_floor, zone3_floor, zone4_floor, zone5_floor, updated_at)
            values (:u, :sport, :method, :max, :rest, :threshold, :z1, :z2, :z3, :z4, :z5, :now)
            on conflict (user_id) do update set sport = excluded.sport, method = excluded.method, max_hr = excluded.max_hr,
                resting_hr = excluded.resting_hr, threshold_hr = excluded.threshold_hr, zone1_floor = excluded.zone1_floor,
                zone2_floor = excluded.zone2_floor, zone3_floor = excluded.zone3_floor, zone4_floor = excluded.zone4_floor,
                zone5_floor = excluded.zone5_floor, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("sport", z.sport).param("method", z.method, Types.VARCHAR)
            .param("max", z.maxHr, Types.INTEGER).param("rest", z.restingHr, Types.INTEGER).param("threshold", z.thresholdHr, Types.INTEGER)
            .param("z1", z.floors[0]).param("z2", z.floors[1]).param("z3", z.floors[2]).param("z4", z.floors[3]).param("z5", z.floors[4])
            .param("now", now.toOffsetDateTime()).update()
    }

    /**
     * Puts Garmin's newer values in the profile, where the app shows them and load is worked out from them: only those
     * given, and only where they differ. Heart rates count as measured.
     */
    fun applyToProfile(userId: UUID, maxHr: Int?, restingHr: Int?, weightKg: Double?, now: Instant): Boolean =
        jdbc.sql(
            """
            update user_profile set
                max_hr = coalesce(:maxHr, max_hr),
                max_hr_source = case when :maxHr is null then max_hr_source else 'MEASURED' end,
                resting_hr = coalesce(:restingHr, resting_hr),
                resting_hr_source = case when :restingHr is null then resting_hr_source else 'MEASURED' end,
                weight_kg = coalesce(:weight, weight_kg),
                version = version + 1, updated_at = :now
            where user_id = :u and (
                (:maxHr is not null and max_hr is distinct from :maxHr)
                or (:restingHr is not null and resting_hr is distinct from :restingHr)
                or (:weight is not null and weight_kg is distinct from :weight))
            """.trimIndent(),
        ).param("u", userId).param("maxHr", maxHr, Types.INTEGER).param("restingHr", restingHr, Types.INTEGER)
            .param("weight", weightKg?.let { Math.round(it * 10) / 10.0 }, Types.NUMERIC).param("now", now.toOffsetDateTime())
            .update() == 1

    private fun ResultSet.toDay() = GarminHealthDay(
        day = getObject("day", LocalDate::class.java),
        sleepSeconds = int("sleep_seconds"), deepSeconds = int("deep_seconds"), lightSeconds = int("light_seconds"),
        remSeconds = int("rem_seconds"), awakeSeconds = int("awake_seconds"), sleepScore = int("sleep_score"),
        hrvNight = int("hrv_night"), hrvWeek = int("hrv_week"), hrvStatus = getString("hrv_status"),
        hrvBalancedLow = int("hrv_balanced_low"), hrvBalancedHigh = int("hrv_balanced_high"),
        restingHr = int("resting_hr"), bodyBatteryHigh = int("body_battery_high"), bodyBatteryLow = int("body_battery_low"),
        bodyBatteryLatest = int("body_battery_latest"), weightKg = getBigDecimal("weight_kg")?.toDouble(),
        steps = int("steps"), stepGoal = int("step_goal"), stressAvg = int("stress_avg"),
        intensityModerate = int("intensity_moderate"), intensityVigorous = int("intensity_vigorous"), intensityGoal = int("intensity_goal"),
    )

    private fun ResultSet.int(column: String): Int? = getInt(column).takeUnless { wasNull() }
}
