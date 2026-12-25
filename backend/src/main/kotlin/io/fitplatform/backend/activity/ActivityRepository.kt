package io.fitplatform.backend.activity

import io.fitplatform.backend.activity.fit.ParsedActivity
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.sync.lockUserChanges
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.BestEffortDto
import io.fitplatform.contracts.api.activity.TrainingEffectDto
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.LongestActivityDto
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.fit.isPhone
import java.sql.ResultSet
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

/** A parsed activity plus everything calculated from it, ready to store. */
class NewActivity(
    val id: UUID,
    val userId: UUID,
    val source: ActivitySource,
    val fitFileKey: String?,
    val fitSha256: ByteArray?,
    val originalFileName: String?,
    val parsed: ParsedActivity,
    val name: String,
    val movingS: Double?,
    val trainingLoad: Double?,
    val trainingLoadMaxHr: Int?,
    val startLat: Double?,
    val startLng: Double?,
    val polyline: String?,
    val splitsKm: List<SplitDto>,
    val splitsMile: List<SplitDto>,
    val bestEfforts: List<BestEffort>,
    val now: Instant,
    /** Its id where it came from. */
    val externalId: String? = null,
)

data class ActivityDetailRow(
    val summary: ActivitySummaryDto,
    val timerS: Double?,
    val maxSpeedMps: Double?,
    val maxHr: Int?,
    val avgCadence: Double?,
    val maxCadence: Double?,
    val avgPower: Int?,
    val maxPower: Int?,
    val totalDescentM: Double?,
    val calories: Int?,
    val deviceTrainingLoad: Double?,
    val startLat: Double?,
    val startLng: Double?,
    val device: DeviceDto?,
    val splitsKm: List<SplitDto>,
    val splitsMile: List<SplitDto>,
    val trainingEffect: TrainingEffectDto? = null,
)

class StoredStream(val metric: StreamMetric, val values: DoubleArray)

data class PageCursor(val startAt: Instant, val id: UUID)

class ActivityChange(val seq: Long, val id: UUID, val deleted: Boolean, val summary: ActivitySummaryDto?)

/** Timer time: elapsed time minus the periods the watch was paused. */
class TimedActivity(val summary: ActivitySummaryDto, val timerS: Double?)

/** A best effort and the run it is from. */
class RecentEffort(val type: EffortType, val elapsedS: Double, val activityId: String, val runStartAt: Instant)

/** An activity at the same time as another. [hasStory]: its owner wrote about it or added photos. */
class Overlap(val id: UUID, val recorder: Recorder, val hasStory: Boolean)

/** How an activity came to be, the one that knows least first. */
enum class Recorder {
    HAND, HEALTH, PHONE, WATCH;

    companion object {
        fun of(source: ActivitySource, device: DeviceDto?) = if (source == ActivitySource.MANUAL) HAND else if (source == ActivitySource.HEALTH) HEALTH else if (device?.isPhone == true) PHONE else WATCH
    }
}

@Repository
class ActivityRepository(private val jdbc: JdbcClient) {

    private val splitsSerializer = ListSerializer(SplitDto.serializer())

    fun findActiveIdBySha(userId: UUID, sha: ByteArray): UUID? =
        jdbc.sql("select id from activity where user_id = :u and fit_sha256 = :sha and deleted_at is null")
            .param("u", userId).param("sha", sha)
            .query { rs, _ -> rs.uuid("id") }.optional().orElse(null)

    /** Whether someone else has this very run: begun in the same second, as long and as far. */
    fun othersHave(userId: UUID, startAt: Instant, elapsedS: Double?, distanceM: Double?): Boolean =
        jdbc.sql(
            """
            select exists (select 1 from activity where start_at = :at and sport = 'RUNNING' and deleted_at is null and user_id <> :u
              and abs(coalesce(elapsed_s, 0) - :elapsed) < 1 and abs(coalesce(distance_m, 0) - :distance) < 1)
            """,
        ).param("at", startAt.toOffsetDateTime()).param("u", userId).param("elapsed", elapsedS ?: 0.0).param("distance", distanceM ?: 0.0)
            .query(Boolean::class.java).single()

    /** Whether it ever came in, deleted since or not. */
    fun knowsExternal(userId: UUID, source: ActivitySource, externalId: String): Boolean =
        jdbc.sql("select exists (select 1 from activity where user_id = :u and source = :s and external_id = :e)")
            .param("u", userId).param("s", source.name).param("e", externalId).query(Boolean::class.java).single()

    /** The same sport at the same time, for at least half of the shorter one: two devices along on one outing. */
    fun findOverlapping(userId: UUID, sport: Sport, startAt: Instant, elapsedS: Double): List<Overlap> =
        jdbc.sql(
            """
            select a.id, a.source, a.device_manufacturer, a.device_product,
                   (a.note is not null or cardinality(a.photos) > 0) as has_story
            from activity a
            where a.user_id = :u and a.sport = :sport and a.deleted_at is null and a.elapsed_s > 0
              and a.start_at between :from and :to
              and extract(epoch from least(a.start_at + a.elapsed_s * interval '1 second', :to) - greatest(a.start_at, :at))
                  >= least(a.elapsed_s, :elapsed) / 2
            """,
        ).param("u", userId).param("sport", sport.name).param("elapsed", elapsedS)
            .param("from", (startAt - 1.days).toOffsetDateTime()).param("to", (startAt + elapsedS.seconds).toOffsetDateTime())
            .param("at", startAt.toOffsetDateTime())
            .query { rs, _ -> Overlap(rs.uuid("id"), Recorder.of(ActivitySource.valueOf(rs.getString("source")), rs.getString("device_manufacturer")?.let { DeviceDto(it, rs.getString("device_product")) }), rs.getBoolean("has_story")) }.list()

    /** Same sport starting within [tolerance] seconds: the same workout recorded or exported twice. */
    fun findActiveIdNear(userId: UUID, sport: Sport, startAt: Instant, toleranceS: Int): UUID? =
        jdbc.sql(
            """
            select id from activity
            where user_id = :u and sport = :sport and deleted_at is null
              and start_at between :from and :to
            order by abs(extract(epoch from start_at - :at)) limit 1
            """,
        ).param("u", userId).param("sport", sport.name)
            .param("from", (startAt - toleranceS.seconds).toOffsetDateTime())
            .param("to", (startAt + toleranceS.seconds).toOffsetDateTime())
            .param("at", startAt.toOffsetDateTime())
            .query { rs, _ -> rs.uuid("id") }.optional().orElse(null)

    @Transactional
    fun insert(a: NewActivity) {
        val p = a.parsed
        jdbc.lockUserChanges(a.userId)
        townUnknown(a.userId)
        jdbc.sql(
            """
            insert into activity (
              id, user_id, source, external_id, fit_file_key, fit_sha256, original_file_name, sport, sub_sport, fit_sport, name,
              start_at, utc_offset_s, elapsed_s, timer_s, moving_s, distance_m, avg_speed_mps, max_speed_mps,
              avg_hr, max_hr, avg_cadence, max_cadence, avg_power, max_power, total_ascent_m, total_descent_m, calories,
              training_load, training_load_method, training_load_max_hr, device_training_load,
              start_lat, start_lng, polyline, splits_km, splits_mile,
              device_manufacturer, device_product, device_software, shoe_id, version, created_at, updated_at, change_seq
            ) values (
              :id, :u, :source, :external, :key, :sha, :fileName, :sport, :subSport, :fitSport, :name,
              :startAt, :offset, :elapsed, :timer, :moving, :distance, :avgSpeed, :maxSpeed,
              :avgHr, :maxHr, :avgCadence, :maxCadence, :avgPower, :maxPower, :ascent, :descent, :calories,
              :load, :loadMethod, :loadMaxHr, :deviceLoad,
              :lat, :lng, :polyline, cast(:splitsKm as jsonb), cast(:splitsMile as jsonb),
              :manufacturer, :product, :software,
              (select s.id from shoe s where s.user_id = :u and s.is_default and :sport = 'RUNNING' and s.in_use_from <= :startAt),
              0, :now, :now, nextval('sync_seq')
            )
            """,
        )
            .param("id", a.id).param("u", a.userId).param("source", a.source.name).param("external", a.externalId)
            .param("key", a.fitFileKey).param("sha", a.fitSha256).param("fileName", a.originalFileName)
            .param("sport", p.sport.name).param("subSport", p.subSport).param("fitSport", p.fitSport).param("name", a.name)
            .param("startAt", p.startAt.toOffsetDateTime()).param("offset", p.utcOffsetS)
            .param("elapsed", p.elapsedS).param("timer", p.timerS).param("moving", a.movingS).param("distance", p.distanceM)
            .param("avgSpeed", p.avgSpeedMps).param("maxSpeed", p.maxSpeedMps)
            .param("avgHr", p.avgHr).param("maxHr", p.maxHr).param("avgCadence", p.avgCadence).param("maxCadence", p.maxCadence)
            .param("avgPower", p.avgPower).param("maxPower", p.maxPower)
            .param("ascent", p.totalAscentM).param("descent", p.totalDescentM).param("calories", p.calories)
            .param("load", a.trainingLoad).param("loadMethod", a.trainingLoad?.let { TRAINING_LOAD_METHOD })
            .param("loadMaxHr", a.trainingLoadMaxHr).param("deviceLoad", p.deviceTrainingLoad)
            .param("lat", a.startLat).param("lng", a.startLng).param("polyline", a.polyline)
            .param("splitsKm", ContractsJson.encodeToString(splitsSerializer, a.splitsKm))
            .param("splitsMile", ContractsJson.encodeToString(splitsSerializer, a.splitsMile))
            .param("manufacturer", p.device?.manufacturer).param("product", p.device?.product)
            .param("software", p.device?.softwareVersion)
            .param("now", a.now.toOffsetDateTime())
            .update()

        p.laps.forEachIndexed { index, lap ->
            jdbc.sql(
                """
                insert into activity_lap (activity_id, lap_index, start_at, elapsed_s, timer_s, distance_m, avg_speed_mps,
                  max_speed_mps, avg_hr, max_hr, avg_cadence, total_ascent_m, total_descent_m, calories, trigger, workout_step_index)
                values (:a, :i, :start, :elapsed, :timer, :distance, :avgSpeed, :maxSpeed, :avgHr, :maxHr, :cadence,
                  :ascent, :descent, :calories, :trigger, :step)
                """,
            ).param("a", a.id).param("i", index).param("start", lap.startAt.toOffsetDateTime())
                .param("elapsed", lap.elapsedS).param("timer", lap.timerS).param("distance", lap.distanceM)
                .param("avgSpeed", lap.avgSpeedMps).param("maxSpeed", lap.maxSpeedMps)
                .param("avgHr", lap.avgHr).param("maxHr", lap.maxHr).param("cadence", lap.avgCadence)
                .param("ascent", lap.totalAscentM).param("descent", lap.totalDescentM).param("calories", lap.calories)
                .param("trigger", lap.trigger).param("step", lap.workoutStepIndex)
                .update()
        }

        val samples = p.samples
        if (samples.size > 0) {
            (listOf(StreamMetric.TIME_OFFSET to samples.time) + samples.columns.toList()).forEach { (metric, values) ->
                val scale = StreamCodec.scaleFor(metric)
                jdbc.sql(
                    """
                    insert into activity_stream (activity_id, metric, encoding, scale, sample_count, data)
                    values (:a, :m, :enc, :scale, :n, :data)
                    """,
                ).param("a", a.id).param("m", metric.name).param("enc", StreamCodec.ENCODING).param("scale", scale)
                    .param("n", values.size).param("data", StreamCodec.encode(values, scale))
                    .update()
            }
        }

        a.bestEfforts.forEach { e ->
            jdbc.sql(
                """
                insert into activity_best_effort (activity_id, effort_type, user_id, elapsed_s, start_offset_s, achieved_at)
                values (:a, :type, :u, :elapsed, :offset, :at)
                """,
            ).param("a", a.id).param("type", e.type.name).param("u", a.userId)
                .param("elapsed", e.elapsedS).param("offset", e.startOffsetS)
                .param("at", (p.startAt + e.startOffsetS.seconds).toOffsetDateTime())
                .update()
        }
    }

    /** With a run more or less, someone's town may be another: it is worked out when it is asked for. */
    private fun townUnknown(userId: UUID) {
        jdbc.sql("insert into runner_town (user_id, changed) values (:u, nextval('sync_seq')) on conflict (user_id) do update set city_id = null, changed = excluded.changed")
            .param("u", userId).update()
    }

    /** Newest first; [after] continues from the last item of the previous page. */
    fun page(userId: UUID, sport: Sport?, from: Instant?, to: Instant?, after: PageCursor?, limit: Int): List<ActivitySummaryDto> {
        val where = StringBuilder("user_id = :u and deleted_at is null")
        val params = mutableMapOf<String, Any>("u" to userId, "limit" to limit)
        sport?.let { where.append(" and sport = :sport"); params["sport"] = it.name }
        from?.let { where.append(" and start_at >= :from"); params["from"] = it.toOffsetDateTime() }
        to?.let { where.append(" and start_at < :to"); params["to"] = it.toOffsetDateTime() }
        after?.let {
            where.append(" and (start_at, id) < (:afterStart, :afterId)")
            params["afterStart"] = it.startAt.toOffsetDateTime()
            params["afterId"] = it.id
        }
        return jdbc.sql("select * from activity where $where order by start_at desc, id desc limit :limit")
            .params(params)
            .query { rs, _ -> rs.toSummary() }
            .list()
    }

    /** Activities that started in [[from], [to]), oldest first, with their timer time (for weekly totals). */
    fun startedBetween(userId: UUID, from: Instant, to: Instant): List<TimedActivity> =
        jdbc.sql(
            """
            select * from activity where user_id = :u and deleted_at is null and start_at >= :from and start_at < :to
            order by start_at, id
            """,
        ).param("u", userId).param("from", from.toOffsetDateTime()).param("to", to.toOffsetDateTime())
            .query { rs, _ -> TimedActivity(rs.toSummary(), rs.doubleOrNull("timer_s")) }
            .list()

    /** An activity that is not deleted, with its timer time. */
    fun findTimed(userId: UUID, id: UUID): TimedActivity? =
        jdbc.sql("select * from activity where id = :id and user_id = :u and deleted_at is null")
            .param("id", id).param("u", userId)
            .query { rs, _ -> TimedActivity(rs.toSummary(), rs.doubleOrNull("timer_s")) }
            .optional().orElse(null)

    fun findDetail(userId: UUID, id: UUID): ActivityDetailRow? =
        jdbc.sql("select * from activity where id = :id and user_id = :u and deleted_at is null")
            .param("id", id).param("u", userId)
            .query { rs, _ ->
                ActivityDetailRow(
                    summary = rs.toSummary(),
                    timerS = rs.doubleOrNull("timer_s"),
                    maxSpeedMps = rs.doubleOrNull("max_speed_mps"),
                    maxHr = rs.intOrNull("max_hr"),
                    avgCadence = rs.doubleOrNull("avg_cadence"),
                    maxCadence = rs.doubleOrNull("max_cadence"),
                    avgPower = rs.intOrNull("avg_power"),
                    maxPower = rs.intOrNull("max_power"),
                    totalDescentM = rs.doubleOrNull("total_descent_m"),
                    calories = rs.intOrNull("calories"),
                    deviceTrainingLoad = rs.doubleOrNull("device_training_load"),
                    startLat = rs.doubleOrNull("start_lat"),
                    startLng = rs.doubleOrNull("start_lng"),
                    device = rs.getString("device_manufacturer")?.let {
                        DeviceDto(it, rs.getString("device_product"), rs.getString("device_software"))
                    },
                    splitsKm = rs.splits("splits_km"),
                    splitsMile = rs.splits("splits_mile"),
                    trainingEffect = TrainingEffectDto(
                        rs.getBigDecimal("garmin_aerobic_te")?.toDouble(), rs.getBigDecimal("garmin_anaerobic_te")?.toDouble(), rs.getString("garmin_te_label"),
                    ).takeIf { it.aerobic != null || it.anaerobic != null || it.label != null },
                )
            }.optional().orElse(null)

    fun laps(activityId: UUID): List<LapDto> =
        jdbc.sql("select * from activity_lap where activity_id = :a order by lap_index")
            .param("a", activityId)
            .query { rs, _ ->
                LapDto(
                    index = rs.getInt("lap_index"),
                    startAt = rs.instant("start_at"),
                    elapsedS = rs.doubleOrNull("elapsed_s"),
                    timerS = rs.doubleOrNull("timer_s"),
                    distanceM = rs.doubleOrNull("distance_m"),
                    avgSpeedMps = rs.doubleOrNull("avg_speed_mps"),
                    maxSpeedMps = rs.doubleOrNull("max_speed_mps"),
                    avgHr = rs.intOrNull("avg_hr"),
                    maxHr = rs.intOrNull("max_hr"),
                    avgCadence = rs.doubleOrNull("avg_cadence"),
                    totalAscentM = rs.doubleOrNull("total_ascent_m"),
                    totalDescentM = rs.doubleOrNull("total_descent_m"),
                    calories = rs.intOrNull("calories"),
                    trigger = rs.getString("trigger"),
                    workoutStepIndex = rs.intOrNull("workout_step_index"),
                )
            }.list()

    /**
     * This activity's best efforts, each ranked against all of the user's activities (1 = fastest ever). Without a
     * rank when its distance isn't one that counts ([measuredOutdoors]).
     */
    fun bestEfforts(activityId: UUID): List<BestEffortDto> =
        jdbc.sql(
            """
            select e.effort_type, e.elapsed_s, e.start_offset_s,
              case when ${measuredOutdoors("a")} then
                1 + (select count(*) from activity_best_effort o join activity oa on oa.id = o.activity_id
                     where o.user_id = e.user_id and o.effort_type = e.effort_type and ${measuredOutdoors("oa")}
                       and (o.elapsed_s < e.elapsed_s or (o.elapsed_s = e.elapsed_s and o.achieved_at < e.achieved_at)))
              end as rank
            from activity_best_effort e join activity a on a.id = e.activity_id where e.activity_id = :a
            """,
        ).param("a", activityId)
            .query { rs, _ ->
                BestEffortDto(
                    type = EffortType.valueOf(rs.getString("effort_type")),
                    elapsedS = rs.getDouble("elapsed_s"),
                    startOffsetS = rs.getDouble("start_offset_s"),
                    prRank = rs.intOrNull("rank")?.takeIf { it <= 3 },
                )
            }.list().sortedBy { it.type.ordinal }

    fun streamMetrics(activityId: UUID): List<StreamMetric> =
        jdbc.sql("select metric from activity_stream where activity_id = :a")
            .param("a", activityId)
            .query { rs, _ -> StreamMetric.valueOf(rs.getString("metric")) }.list().sortedBy { it.ordinal }

    fun streams(activityId: UUID, metrics: Set<StreamMetric>): List<StoredStream> =
        jdbc.sql("select metric, encoding, scale, sample_count, data from activity_stream where activity_id = :a and metric in (:m)")
            .param("a", activityId).param("m", metrics.map { it.name })
            .query { rs, _ ->
                check(rs.getString("encoding") == StreamCodec.ENCODING) { "Unknown stream encoding" }
                StoredStream(
                    StreamMetric.valueOf(rs.getString("metric")),
                    StreamCodec.decode(rs.getBytes("data"), rs.getDouble("scale"), rs.getInt("sample_count")),
                )
            }.list()

    /**
     * Marks the activity deleted and removes its laps, samples and best efforts. The row stays as a tombstone for
     * sync, keeping only its id, sport and start time: route, place, name, file and measurements are cleared. Returns the original file's storage key, "" when it has none, or null if not found.
     */
    @Transactional
    fun softDelete(userId: UUID, id: UUID, now: Instant): List<String>? {
        jdbc.lockUserChanges(userId)
        townUnknown(userId)
        // The row stays only so other devices learn of the deletion (sync sends its id): everything personal goes.
        // The old file key is read in the same statement, before it is cleared, so the caller can delete the file.
        val keys = jdbc.sql(
            """
            update activity a set deleted_at = :now, updated_at = :now, version = a.version + 1, change_seq = nextval('sync_seq'),
                name = '', fit_file_key = null, fit_sha256 = null, original_file_name = null, sub_sport = null, fit_sport = null,
                utc_offset_s = null, elapsed_s = null, timer_s = null, moving_s = null, distance_m = null,
                avg_speed_mps = null, max_speed_mps = null, avg_hr = null, max_hr = null, avg_cadence = null, max_cadence = null,
                avg_power = null, max_power = null, total_ascent_m = null, total_descent_m = null, calories = null,
                training_load = null, training_load_method = null, training_load_max_hr = null, device_training_load = null,
                start_lat = null, start_lng = null, polyline = null, splits_km = null, splits_mile = null,
                device_manufacturer = null, device_product = null, device_software = null,
                garmin_aerobic_te = null, garmin_anaerobic_te = null, garmin_te_label = null,
                note = null, photos = '{}'
            from (select id, fit_file_key, photos from activity where id = :id for update) old
            where a.id = old.id and a.user_id = :u and a.deleted_at is null
            returning old.fit_file_key as key, old.photos as photos
            """,
        ).param("now", now.toOffsetDateTime()).param("id", id).param("u", userId)
            .query { rs, _ -> listOfNotNull(rs.getString("key")) + rs.photos().map { photoKey(userId, it) } }.optional().orElse(null) ?: return null
        for (table in listOf("activity_lap", "activity_stream", "activity_best_effort", "gym_session", "cheer", "run_comment", "segment_try", "treasure_find", "town_checked", "run_streets")) {
            jdbc.sql("delete from $table where activity_id = :id").param("id", id).update()
        }
        return keys
    }

    /** Null when there is no such activity. */
    @Transactional
    fun saveStory(userId: UUID, id: UUID, name: String, note: String?, hidden: Boolean?, now: Instant): ActivitySummaryDto? =
        changed(userId, id, now, "name = :name, note = cast(:note as text), hidden = coalesce(cast(:hidden as boolean), hidden)", mapOf("name" to name, "note" to note, "hidden" to hidden))

    /** Null when there is no such activity, or it has as many as fit. */
    @Transactional
    fun addPhoto(userId: UUID, id: UUID, photo: UUID, now: Instant): ActivitySummaryDto? =
        changed(userId, id, now, "photos = photos || :photo", mapOf("photo" to photo), "cardinality(photos) < ${ApiPaths.ACTIVITY_MAX_PHOTOS}")

    @Transactional
    fun removePhoto(userId: UUID, id: UUID, photo: UUID, now: Instant): ActivitySummaryDto? =
        changed(userId, id, now, "photos = array_remove(photos, :photo)", mapOf("photo" to photo), ":photo = any(photos)")

    private fun changed(userId: UUID, id: UUID, now: Instant, set: String, params: Map<String, Any?>, where: String = "true"): ActivitySummaryDto? {
        jdbc.lockUserChanges(userId)
        return jdbc.sql(
            """
            update activity set $set, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id and user_id = :u and deleted_at is null and $where returning *
            """,
        ).params(params).param("now", now.toOffsetDateTime()).param("id", id).param("u", userId)
            .query { rs, _ -> rs.toSummary() }.optional().orElse(null)
    }

    /** Whether any of these activities was recorded on a Garmin device or sent by Garmin. */
    fun anyGarminSourced(userId: UUID, ids: Collection<String>): Boolean {
        if (ids.isEmpty()) return false
        return jdbc.sql(
            """
            select exists (
                select 1 from activity where user_id = :u and id in (:ids)
                and (source = 'GARMIN' or lower(device_manufacturer) = 'garmin')
            )
            """,
        ).param("u", userId).param("ids", ids.distinct().map(UUID::fromString))
            .query { rs, _ -> rs.getBoolean(1) }.single()
    }

    /** The fastest of each distance, in runs measured outdoors ([measuredOutdoors]). */
    fun personalRecords(userId: UUID): List<PersonalRecordDto> =
        jdbc.sql(
            """
            select distinct on (e.effort_type) e.effort_type, e.elapsed_s, e.achieved_at, a.id, a.name
            from activity_best_effort e join activity a on a.id = e.activity_id
            where e.user_id = :u and a.deleted_at is null and ${measuredOutdoors("a")}
            order by e.effort_type, e.elapsed_s, e.achieved_at
            """,
        ).param("u", userId)
            .query { rs, _ ->
                PersonalRecordDto(
                    type = EffortType.valueOf(rs.getString("effort_type")),
                    elapsedS = rs.getDouble("elapsed_s"),
                    activityId = rs.uuid("id").toString(),
                    activityName = rs.getString("name"),
                    achievedAt = rs.instant("achieved_at"),
                )
            }.list().sortedBy { it.type.ordinal }

    /** Best efforts of runs measured outdoors that started in [[from], [to]), for fitness from recent running. */
    fun bestEffortsBetween(userId: UUID, from: Instant, to: Instant): List<RecentEffort> =
        jdbc.sql(
            """
            select e.effort_type, e.elapsed_s, a.id, a.start_at from activity_best_effort e join activity a on a.id = e.activity_id
            where e.user_id = :u and a.deleted_at is null and a.start_at >= :from and a.start_at < :to and ${measuredOutdoors("a")}
            order by a.start_at, e.effort_type
            """,
        ).param("u", userId).param("from", from.toOffsetDateTime()).param("to", to.toOffsetDateTime())
            .query { rs, _ ->
                RecentEffort(EffortType.valueOf(rs.getString("effort_type")), rs.getDouble("elapsed_s"), rs.uuid("id").toString(), rs.instant("start_at"))
            }.list()

    /** Runs measured outdoors ([measuredOutdoors]) that started in [[from], [to]). */
    fun outdoorRunIds(userId: UUID, from: Instant, to: Instant): List<UUID> = outdoorRuns(userId, from, to).map { it.first }

    /** As [outdoorRunIds], each with when it started; oldest first. */
    fun outdoorRuns(userId: UUID, from: Instant, to: Instant): List<Pair<UUID, Instant>> =
        jdbc.sql(
            """
            select a.id, a.start_at from activity a where a.user_id = :u and a.deleted_at is null and a.sport = 'RUNNING'
              and a.start_at >= :from and a.start_at < :to and ${measuredOutdoors("a")}
            order by a.start_at
            """,
        ).param("u", userId).param("from", from.toOffsetDateTime()).param("to", to.toOffsetDateTime())
            .query { rs, _ -> rs.uuid("id") to rs.instant("start_at") }.list()

    /** The longest run measured outdoors ([measuredOutdoors]). */
    fun longestRun(userId: UUID): LongestActivityDto? =
        jdbc.sql(
            """
            select a.id, a.name, a.distance_m, a.start_at from activity a
            where a.user_id = :u and a.deleted_at is null and a.sport = 'RUNNING' and a.distance_m is not null and ${measuredOutdoors("a")}
            order by a.distance_m desc, a.start_at limit 1
            """,
        ).param("u", userId)
            .query { rs, _ ->
                LongestActivityDto(rs.getDouble("distance_m"), rs.uuid("id").toString(), rs.getString("name"), rs.instant("start_at"))
            }.optional().orElse(null)

    /** Activities changed after [since] (tombstones included unless this is a first sync), oldest change first. */
    fun changesSince(userId: UUID, since: Long, limit: Int): List<ActivityChange> =
        jdbc.sql(
            """
            select * from activity
            where user_id = :u and change_seq > :since and (deleted_at is null or :since > 0)
            order by change_seq limit :limit
            """,
        ).param("u", userId).param("since", since).param("limit", limit)
            .query { rs, _ ->
                ActivityChange(
                    seq = rs.getLong("change_seq"),
                    id = rs.uuid("id"),
                    deleted = rs.getObject("deleted_at") != null,
                    summary = if (rs.getObject("deleted_at") == null) rs.toSummary() else null,
                )
            }.list()

    private fun ResultSet.toSummary(): ActivitySummaryDto {
        val load = doubleOrNull("training_load")
        return ActivitySummaryDto(
            id = uuid("id").toString(),
            source = ActivitySource.valueOf(getString("source")),
            sport = Sport.valueOf(getString("sport")),
            subSport = getString("sub_sport"),
            name = getString("name"),
            startAt = instant("start_at"),
            utcOffsetS = intOrNull("utc_offset_s"),
            elapsedS = doubleOrNull("elapsed_s"),
            movingS = doubleOrNull("moving_s"),
            distanceM = doubleOrNull("distance_m"),
            avgSpeedMps = doubleOrNull("avg_speed_mps"),
            avgHr = intOrNull("avg_hr"),
            totalAscentM = doubleOrNull("total_ascent_m"),
            trainingLoad = load?.let { SourcedValue(it, MetricSource.CALCULATED, getString("training_load_method")) },
            polyline = getString("polyline"),
            version = getLong("version"),
            device = getString("device_manufacturer")?.let { DeviceDto(it, getString("device_product"), getString("device_software")) },
            note = getString("note"),
            photos = photos().map { it.toString() },
            hidden = getBoolean("hidden"),
        )
    }

    private fun ResultSet.photos(): List<UUID> = (getArray("photos").array as Array<*>).map { it as UUID }

    private fun ResultSet.splits(column: String): List<SplitDto> =
        getString(column)?.let { ContractsJson.decodeFromString(splitsSerializer, it) } ?: emptyList()

    companion object {
        const val TRAINING_LOAD_METHOD = "edwards-trimp"

        /**
         * Whether the activity row [alias] has a distance to hold a record or say how fit you are: measured by GPS,
         * outdoors. On a treadmill, or anywhere without GPS, it is the watch's guess from your arm.
         */
        private fun measuredOutdoors(alias: String) =
            "($alias.polyline is not null and coalesce($alias.sub_sport, '') not in ('TREADMILL', 'INDOOR_RUNNING', 'VIRTUAL_ACTIVITY'))"

        fun photoKey(userId: UUID, photo: UUID) = "activity-photo/$userId/$photo.jpg"

        fun cadenceUnitFor(sport: Sport): CadenceUnit? = when (sport) {
            Sport.RUNNING, Sport.WALKING, Sport.HIKING -> CadenceUnit.STEPS_PER_MIN
            Sport.MULTISPORT -> null
            else -> CadenceUnit.RPM
        }
    }
}

private fun ResultSet.doubleOrNull(column: String): Double? = getDouble(column).takeUnless { wasNull() }

private fun ResultSet.intOrNull(column: String): Int? = getInt(column).takeUnless { wasNull() }
