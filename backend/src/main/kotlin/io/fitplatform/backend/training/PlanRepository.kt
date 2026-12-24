package io.fitplatform.backend.training

import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.sync.lockUserChanges
import io.fitplatform.backend.training.matching.Compliance
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.plan.PlanWarningDto
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import java.sql.ResultSet
import java.sql.Types
import java.util.UUID
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.builtins.ListSerializer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

class PlanRow(
    val id: UUID,
    val userId: UUID,
    val status: PlanStatus,
    val goal: TrainingGoal,
    val raceDate: LocalDate?,
    val targetTimeSeconds: Int?,
    val goalPaceSecondsPerKm: Int?,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val inputs: PlanInputsDto,
    val warnings: List<PlanWarningDto>,
    val generator: String,
    val generatorVersion: String,
    val pausedOn: LocalDate?,
    val approvedAt: Instant?,
    val createdAt: Instant,
    val version: Long,
) {
    fun summary() = PlanSummaryDto(
        id.toString(), status, goal, raceDate, targetTimeSeconds, goalPaceSecondsPerKm, startDate, endDate, pausedOn,
        createdAt, approvedAt, version, inputs.focus,
    )
}

class WeekRow(val planId: UUID, val index: Int, val startsOn: LocalDate, val phase: TrainingPhase)

/** A week as generated, with its planned volume at the time. */
class NewWeek(val index: Int, val startsOn: LocalDate, val phase: TrainingPhase, val seconds: Int, val meters: Int?, val load: Int?)

class NewWorkout(
    val scheduledOn: LocalDate,
    val kind: ScheduledWorkoutKind,
    val role: WorkoutRole?,
    val definition: WorkoutDefinition,
    val estimate: WorkoutEstimate,
)

/** A workout's match: the activity, how and when it was matched, and the comparison. */
class StoredMatch(val activityId: UUID, val method: MatchMethod, val at: Instant, val compliance: Compliance)

/**
 * Plans, their weeks and scheduled workouts. Every write takes the user's change lock and a new `change_seq`, so the
 * sync feed can serve them. Workouts of a DRAFT plan are invisible here except through [workoutsOfPlan].
 */
@Repository
class PlanRepository(private val jdbc: JdbcClient) {

    // ── Plans ──────────────────────────────────────────────────────

    fun insertPlan(plan: PlanRow, weeks: List<NewWeek>, workouts: List<NewWorkout>, now: Instant) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            insert into training_plan (id, user_id, status, goal, race_date, target_time_s, goal_pace_s_per_km,
              start_date, end_date, inputs, warnings, generator, generator_version, version, created_at, updated_at)
            values (:id, :u, :status, :goal, :race, :target, :pace, :start, :end, cast(:inputs as jsonb),
              cast(:warnings as jsonb), :generator, :generatorVersion, 0, :now, :now)
            """,
        )
            .param("id", plan.id).param("u", plan.userId).param("status", plan.status.name).param("goal", plan.goal.name)
            .param("race", plan.raceDate?.toJavaLocalDate()).param("target", plan.targetTimeSeconds)
            .param("pace", plan.goalPaceSecondsPerKm).param("start", plan.startDate.toJavaLocalDate())
            .param("end", plan.endDate.toJavaLocalDate())
            .param("inputs", ContractsJson.encodeToString(PlanInputsDto.serializer(), plan.inputs))
            .param("warnings", ContractsJson.encodeToString(warningsSerializer, plan.warnings))
            .param("generator", plan.generator).param("generatorVersion", plan.generatorVersion)
            .param("now", now.toOffsetDateTime())
            .update()
        insertWeeks(plan.id, weeks)
        workouts.forEach { insertWorkout(Uuid7.next(), plan.userId, plan.id, it, now, lock = false) }
    }

    private fun insertWeeks(planId: UUID, weeks: List<NewWeek>) = weeks.forEach { w ->
        jdbc.sql(
            """
            insert into training_week (plan_id, week_index, starts_on, phase, planned_duration_s, planned_distance_m, planned_load)
            values (:plan, :index, :starts, :phase, :seconds, :meters, :load)
            """,
        ).param("plan", planId).param("index", w.index).param("starts", w.startsOn.toJavaLocalDate())
            .param("phase", w.phase.name).param("seconds", w.seconds).param("meters", w.meters).param("load", w.load)
            .update()
    }

    /**
     * Puts [weeks] and [workouts] in the place of the plan's from [from], a Monday, on. What was done stays, and so does
     * the race, which others may hold on to.
     */
    fun replaceFrom(plan: PlanRow, from: LocalDate, weeks: List<NewWeek>, workouts: List<NewWorkout>, now: Instant) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update scheduled_workout set deleted_at = :now, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where plan_id = :p and deleted_at is null and status <> 'COMPLETED' and kind <> 'RACE' and scheduled_on >= :from
            """,
        ).param("p", plan.id).param("from", from.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update()
        jdbc.sql("delete from training_week where plan_id = :p and starts_on >= :from")
            .param("p", plan.id).param("from", from.toJavaLocalDate()).update()
        insertWeeks(plan.id, weeks)
        workouts.forEach { insertWorkout(Uuid7.next(), plan.userId, plan.id, it, now, lock = false) }
    }

    fun findPlan(userId: UUID, id: UUID, forUpdate: Boolean = false): PlanRow? =
        jdbc.sql("select * from training_plan where id = :id and user_id = :u ${if (forUpdate) "for update" else ""}")
            .param("id", id).param("u", userId)
            .query { rs, _ -> rs.toPlan() }.optional().orElse(null)

    /** Newest first. */
    fun listPlans(userId: UUID): List<PlanRow> =
        jdbc.sql("select * from training_plan where user_id = :u order by created_at desc, id desc limit 100")
            .param("u", userId)
            .query { rs, _ -> rs.toPlan() }.list()

    /** The plan that is active or paused, if any. */
    fun currentPlan(userId: UUID): PlanRow? =
        jdbc.sql("select * from training_plan where user_id = :u and status in ('ACTIVE', 'PAUSED')")
            .param("u", userId)
            .query { rs, _ -> rs.toPlan() }.optional().orElse(null)

    /** Plans past their last day become COMPLETED: the rule of [effectiveStatus], recorded. */
    fun completeEnded(userId: UUID, today: LocalDate, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update training_plan set status = 'COMPLETED', paused_on = null, ended_at = :now, updated_at = :now,
              version = version + 1, change_seq = nextval('sync_seq')
            where user_id = :u and end_date < :today
              and (status = 'ACTIVE' or (status = 'PAUSED' and goal not in ('GENERAL_FITNESS', 'FIRST_FIVE_K')))
            """,
        ).param("u", userId).param("today", today.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update()
    }

    fun updateStatus(
        plan: PlanRow,
        status: PlanStatus,
        now: Instant,
        pausedOn: LocalDate? = null,
        approved: Boolean = false,
        ended: Boolean = false,
    ) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update training_plan set status = :status, paused_on = :pausedOn,
              approved_at = case when :approved then :now else approved_at end,
              ended_at = case when :ended then :now else ended_at end,
              updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id
            """,
        ).param("id", plan.id).param("status", status.name).param("pausedOn", pausedOn?.toJavaLocalDate())
            .param("approved", approved).param("ended", ended).param("now", now.toOffsetDateTime())
            .update()
        // The plan's workouts appear on (or leave) the calendar with it: other devices must hear about them.
        touchWorkoutsOfPlan(plan.id)
    }

    /** What a plan is built from from now on; its workouts are changed one by one. */
    fun updateInputs(plan: PlanRow, inputs: PlanInputsDto, now: Instant, warnings: List<PlanWarningDto> = plan.warnings, generatorVersion: String = plan.generatorVersion) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update training_plan set inputs = cast(:inputs as jsonb), warnings = cast(:warnings as jsonb), generator_version = :generator,
              updated_at = :now, version = version + 1, change_seq = nextval('sync_seq') where id = :id
            """,
        ).param("id", plan.id).param("inputs", ContractsJson.encodeToString(PlanInputsDto.serializer(), inputs))
            .param("warnings", ContractsJson.encodeToString(warningsSerializer, warnings)).param("generator", generatorVersion)
            .param("now", now.toOffsetDateTime()).update()
    }

    /** Deletes the user's drafts other than [keep], with their weeks and workouts. */
    fun deleteDrafts(userId: UUID, keep: UUID? = null) {
        if (keep == null) {
            jdbc.sql("delete from training_plan where user_id = :u and status = 'DRAFT'").param("u", userId).update()
        } else {
            jdbc.sql("delete from training_plan where user_id = :u and status = 'DRAFT' and id <> :keep")
                .param("u", userId).param("keep", keep).update()
        }
    }

    /** The plan's weeks, workouts and breaks go with it. */
    fun deletePast(userId: UUID, id: UUID) {
        jdbc.lockUserChanges(userId)
        jdbc.sql("delete from training_plan where id = :id and user_id = :u and status in ('COMPLETED', 'ABANDONED')")
            .param("id", id).param("u", userId).update()
    }

    fun deleteDraft(userId: UUID, id: UUID) {
        jdbc.sql("delete from training_plan where id = :id and user_id = :u and status = 'DRAFT'").param("id", id).param("u", userId).update()
    }

    fun weeksOf(planId: UUID): List<WeekRow> =
        jdbc.sql("select * from training_week where plan_id = :p order by week_index")
            .param("p", planId)
            .query { rs, _ -> rs.toWeek() }.list()

    /** Weeks of the user's plans (drafts excluded) starting in [[from], [to]]; the newest plan first. */
    fun weeksBetween(userId: UUID, from: LocalDate, to: LocalDate): List<WeekRow> =
        jdbc.sql(
            """
            select w.* from training_week w join training_plan p on p.id = w.plan_id
            where p.user_id = :u and p.status <> 'DRAFT' and w.starts_on between :from and :to
            order by p.created_at desc, p.id desc, w.week_index
            """,
        ).param("u", userId).param("from", from.toJavaLocalDate()).param("to", to.toJavaLocalDate())
            .query { rs, _ -> rs.toWeek() }.list()

    /**
     * Moves the rest of a plan [days] later: its workouts from [fromDate] on that were not done (planned or skipped),
     * its weeks starting from [fromWeekStart] on, and its last day.
     */
    fun shiftPlan(plan: PlanRow, fromDate: LocalDate, fromWeekStart: LocalDate, days: Int, now: Instant) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update scheduled_workout set scheduled_on = scheduled_on + :days, updated_at = :now, version = version + 1,
              change_seq = nextval('sync_seq')
            where plan_id = :p and deleted_at is null and status <> 'COMPLETED' and scheduled_on >= :from
            """,
        ).param("p", plan.id).param("days", days).param("from", fromDate.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update()
        jdbc.sql("update training_week set starts_on = starts_on + :days where plan_id = :p and starts_on >= :from")
            .param("p", plan.id).param("days", days).param("from", fromWeekStart.toJavaLocalDate()).update()
        jdbc.sql("update training_plan set end_date = end_date + :days where id = :p")
            .param("p", plan.id).param("days", days).update()
    }

    // ── Scheduled workouts ────────────────────────────────────────

    fun insertWorkout(id: UUID, userId: UUID, planId: UUID?, w: NewWorkout, now: Instant, lock: Boolean = true) {
        if (lock) jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            insert into scheduled_workout (id, user_id, plan_id, scheduled_on, kind, role, sport, definition, estimate,
              status, version, created_at, updated_at)
            values (:id, :u, :plan, :on, :kind, :role, :sport, cast(:definition as jsonb), cast(:estimate as jsonb),
              'PLANNED', 0, :now, :now)
            """,
        )
            .param("id", id).param("u", userId).param("plan", planId).param("on", w.scheduledOn.toJavaLocalDate())
            .param("kind", w.kind.name).param("role", w.role?.name).param("sport", w.definition.sport.name)
            .param("definition", ContractsJson.encodeToString(WorkoutDefinition.serializer(), w.definition))
            .param("estimate", ContractsJson.encodeToString(WorkoutEstimate.serializer(), w.estimate))
            .param("now", now.toOffsetDateTime())
            .update()
    }

    /** All of a plan's workouts, drafts included, by date. */
    fun workoutsOfPlan(planId: UUID): List<ScheduledWorkoutDto> =
        jdbc.sql("select w.*, $SUMMARY from scheduled_workout w where plan_id = :p and deleted_at is null order by scheduled_on, created_at, id")
            .param("p", planId)
            .query { rs, _ -> rs.toWorkout() }.list()

    /**
     * The user's workouts on [[from], [to]] (not deleted, not of a draft), by date. Those of plans that were stopped
     * are history: [stopped] false leaves them out, as the calendar does.
     */
    fun workoutsBetween(userId: UUID, from: LocalDate, to: LocalDate, stopped: Boolean = true): List<ScheduledWorkoutDto> =
        jdbc.sql(
            """
            select w.*, $SUMMARY from scheduled_workout w left join training_plan p on p.id = w.plan_id
            where w.user_id = :u and w.deleted_at is null and (p.id is null or p.status <> 'DRAFT')
              and w.scheduled_on between :from and :to
              ${if (stopped) "" else "and (p.id is null or p.status <> 'ABANDONED')"}
            order by w.scheduled_on, w.created_at, w.id
            """,
        ).param("u", userId).param("from", from.toJavaLocalDate()).param("to", to.toJavaLocalDate())
            .query { rs, _ -> rs.toWorkout() }.list()

    /** A workout on the calendar: not deleted, not of a draft. */
    fun findWorkout(userId: UUID, id: UUID, forUpdate: Boolean = false): ScheduledWorkoutDto? =
        jdbc.sql(
            """
            select w.*, $SUMMARY from scheduled_workout w left join training_plan p on p.id = w.plan_id
            where w.id = :id and w.user_id = :u and w.deleted_at is null and (p.id is null or p.status <> 'DRAFT')
            ${if (forUpdate) "for update of w" else ""}
            """,
        ).param("id", id).param("u", userId)
            .query { rs, _ -> rs.toWorkout() }.optional().orElse(null)

    /** Returns false when [expectedVersion] is stale. */
    fun updateWorkout(
        userId: UUID,
        id: UUID,
        expectedVersion: Long,
        scheduledOn: LocalDate,
        definition: WorkoutDefinition,
        estimate: WorkoutEstimate,
        now: Instant,
        /** What it is for from now on; null leaves it. */
        role: WorkoutRole? = null,
    ): Boolean {
        jdbc.lockUserChanges(userId)
        return jdbc.sql(
            """
            update scheduled_workout set scheduled_on = :on, sport = :sport, definition = cast(:definition as jsonb),
              estimate = cast(:estimate as jsonb), role = coalesce(:role, role), updated_at = :now, version = version + 1,
              change_seq = nextval('sync_seq')
            where id = :id and user_id = :u and version = :version and deleted_at is null
            """,
        )
            .param("id", id).param("u", userId).param("version", expectedVersion)
            .param("on", scheduledOn.toJavaLocalDate()).param("sport", definition.sport.name).param("role", role?.name, Types.VARCHAR)
            .param("definition", ContractsJson.encodeToString(WorkoutDefinition.serializer(), definition))
            .param("estimate", ContractsJson.encodeToString(WorkoutEstimate.serializer(), estimate))
            .param("now", now.toOffsetDateTime())
            .update() == 1
    }

    fun setWorkoutStatus(userId: UUID, id: UUID, status: ScheduledWorkoutStatus, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update scheduled_workout set status = :status, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id and user_id = :u
            """,
        ).param("id", id).param("u", userId).param("status", status.name).param("now", now.toOffsetDateTime()).update()
    }

    fun setFeeling(userId: UUID, id: UUID, feeling: RunFeeling?, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update scheduled_workout set feeling = :feeling, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id and user_id = :u
            """,
        ).param("id", id).param("u", userId).param("feeling", feeling?.name, Types.VARCHAR).param("now", now.toOffsetDateTime()).update()
    }

    fun deleteWorkout(userId: UUID, id: UUID, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update scheduled_workout set deleted_at = :now, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id and user_id = :u and deleted_at is null
            """,
        ).param("id", id).param("u", userId).param("now", now.toOffsetDateTime()).update()
    }

    /** Removes the plan's planned workouts from [fromDate] on: what is left to do when a plan is abandoned. */
    fun deletePlannedFrom(plan: PlanRow, fromDate: LocalDate, now: Instant) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update scheduled_workout set deleted_at = :now, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where plan_id = :p and deleted_at is null and status = 'PLANNED' and scheduled_on >= :from
            """,
        ).param("p", plan.id).param("from", fromDate.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update()
    }

    /** Removes the plan's strength still to do from [fromDate] on. */
    fun deleteStrengthFrom(plan: PlanRow, fromDate: LocalDate, now: Instant) {
        jdbc.lockUserChanges(plan.userId)
        jdbc.sql(
            """
            update scheduled_workout set deleted_at = :now, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where plan_id = :p and deleted_at is null and status = 'PLANNED' and sport = 'STRENGTH' and scheduled_on >= :from
            """,
        ).param("p", plan.id).param("from", fromDate.toJavaLocalDate()).param("now", now.toOffsetDateTime()).update()
    }

    // ── Matching ──────────────────────────────────────────────────

    /** Links the workout to the activity that completed it, with the comparison, or (activity null) unlinks it. */
    fun setMatch(userId: UUID, workoutId: UUID, activityId: UUID?, method: MatchMethod?, compliance: Compliance?, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update scheduled_workout set status = :status, completed_activity_id = :a, matched_by = :by, matched_at = :at,
              compliance = cast(:compliance as jsonb), feeling = case when :status = 'COMPLETED' then feeling end, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where id = :id and user_id = :u
            """,
        )
            .param("id", workoutId).param("u", userId)
            .param("status", (if (activityId == null) ScheduledWorkoutStatus.PLANNED else ScheduledWorkoutStatus.COMPLETED).name)
            .param("a", activityId).param("by", method?.name).param("at", activityId?.let { now.toOffsetDateTime() })
            .param("compliance", compliance?.let { ContractsJson.encodeToString(Compliance.serializer(), it) })
            .param("now", now.toOffsetDateTime())
            .update()
    }

    /** The workout on the calendar that this activity completed, if any. */
    fun workoutMatchedTo(userId: UUID, activityId: UUID): ScheduledWorkoutDto? =
        jdbc.sql(
            """
            select w.*, $SUMMARY from scheduled_workout w
            where w.user_id = :u and w.completed_activity_id = :a and w.deleted_at is null
            """,
        ).param("u", userId).param("a", activityId)
            .query { rs, _ -> rs.toWorkout() }.optional().orElse(null)

    /** Which of these activities complete a workout. */
    fun matchedActivities(userId: UUID, activityIds: Collection<UUID>): Set<UUID> =
        if (activityIds.isEmpty()) {
            emptySet()
        } else {
            jdbc.sql("select completed_activity_id from scheduled_workout where user_id = :u and completed_activity_id in (:a) and deleted_at is null")
                .param("u", userId).param("a", activityIds)
                .query { rs, _ -> rs.uuid("completed_activity_id") }.set()
        }

    /** The comparison stored when the workout was matched, with when and how. */
    fun findComparison(userId: UUID, workoutId: UUID): StoredMatch? =
        jdbc.sql(
            """
            select completed_activity_id, matched_by, matched_at, compliance from scheduled_workout
            where id = :id and user_id = :u and deleted_at is null and completed_activity_id is not null and compliance is not null
            """,
        ).param("id", workoutId).param("u", userId)
            .query { rs, _ ->
                StoredMatch(
                    activityId = rs.uuid("completed_activity_id"),
                    method = MatchMethod.valueOf(rs.getString("matched_by")),
                    at = rs.instant("matched_at"),
                    compliance = ContractsJson.decodeFromString(Compliance.serializer(), rs.getString("compliance")),
                )
            }.optional().orElse(null)

    /** Puts the workouts this activity completed back to planned: the activity was deleted. */
    fun unmatchActivity(userId: UUID, activityId: UUID, now: Instant) {
        jdbc.lockUserChanges(userId)
        jdbc.sql(
            """
            update scheduled_workout set status = 'PLANNED', completed_activity_id = null, matched_by = null, matched_at = null,
              compliance = null, feeling = null, updated_at = :now, version = version + 1, change_seq = nextval('sync_seq')
            where user_id = :u and completed_activity_id = :a
            """,
        ).param("u", userId).param("a", activityId).param("now", now.toOffsetDateTime()).update()
    }

    /** Pairs of (workout, activity) the user said are not a match. */
    fun dismissals(workoutIds: Collection<UUID>): Set<Pair<UUID, UUID>> =
        if (workoutIds.isEmpty()) {
            emptySet()
        } else {
            jdbc.sql("select scheduled_workout_id, activity_id from workout_match_dismissal where scheduled_workout_id in (:w)")
                .param("w", workoutIds)
                .query { rs, _ -> rs.uuid("scheduled_workout_id") to rs.uuid("activity_id") }.set()
        }

    fun dismiss(workoutId: UUID, activityId: UUID, now: Instant) {
        jdbc.sql(
            """
            insert into workout_match_dismissal (scheduled_workout_id, activity_id, created_at) values (:w, :a, :now)
            on conflict do nothing
            """,
        ).param("w", workoutId).param("a", activityId).param("now", now.toOffsetDateTime()).update()
    }

    fun undismiss(workoutId: UUID, activityId: UUID) {
        jdbc.sql("delete from workout_match_dismissal where scheduled_workout_id = :w and activity_id = :a")
            .param("w", workoutId).param("a", activityId).update()
    }

    private fun touchWorkoutsOfPlan(planId: UUID) {
        jdbc.sql("update scheduled_workout set change_seq = nextval('sync_seq') where plan_id = :p")
            .param("p", planId).update()
    }

    // ── Mapping ───────────────────────────────────────────────────

    private fun ResultSet.toPlan() = PlanRow(
        id = uuid("id"),
        userId = uuid("user_id"),
        status = PlanStatus.valueOf(getString("status")),
        goal = TrainingGoal.valueOf(getString("goal")),
        raceDate = date("race_date"),
        targetTimeSeconds = intOrNull("target_time_s"),
        goalPaceSecondsPerKm = intOrNull("goal_pace_s_per_km"),
        startDate = date("start_date")!!,
        endDate = date("end_date")!!,
        inputs = ContractsJson.decodeFromString(PlanInputsDto.serializer(), getString("inputs")),
        warnings = ContractsJson.decodeFromString(warningsSerializer, getString("warnings")),
        generator = getString("generator"),
        generatorVersion = getString("generator_version"),
        pausedOn = date("paused_on"),
        approvedAt = instantOrNull("approved_at"),
        createdAt = instant("created_at"),
        version = getLong("version"),
    )

    private fun ResultSet.toWeek() = WeekRow(
        planId = uuid("plan_id"),
        index = getInt("week_index"),
        startsOn = date("starts_on")!!,
        phase = TrainingPhase.valueOf(getString("phase")),
    )

    private fun ResultSet.toWorkout() = ScheduledWorkoutDto(
        id = uuid("id").toString(),
        planId = getObject("plan_id", UUID::class.java)?.toString(),
        scheduledOn = date("scheduled_on")!!,
        kind = ScheduledWorkoutKind.valueOf(getString("kind")),
        role = getString("role")?.let(WorkoutRole::valueOf),
        definition = ContractsJson.decodeFromString(WorkoutDefinition.serializer(), getString("definition")),
        estimate = ContractsJson.decodeFromString(WorkoutEstimate.serializer(), getString("estimate")),
        status = ScheduledWorkoutStatus.valueOf(getString("status")),
        completedActivityId = getObject("completed_activity_id", UUID::class.java)?.toString(),
        matchedBy = getString("matched_by")?.let(MatchMethod::valueOf),
        feeling = getString("feeling")?.let(RunFeeling::valueOf),
        compliance = getString("compliance_summary")?.let { ContractsJson.decodeFromString(ComplianceSummaryDto.serializer(), it) },
        version = getLong("version"),
        updatedAt = instant("updated_at"),
    )

    private fun ResultSet.date(column: String): LocalDate? = getObject(column, java.time.LocalDate::class.java)?.toKotlinLocalDate()

    private fun ResultSet.intOrNull(column: String): Int? = getInt(column).takeUnless { wasNull() }

    private companion object {
        /** A workout row also reads the summary of its comparison, not every step of it. */
        const val SUMMARY = "w.compliance -> 'summary' as compliance_summary"
        val warningsSerializer = ListSerializer(PlanWarningDto.serializer())
    }
}
