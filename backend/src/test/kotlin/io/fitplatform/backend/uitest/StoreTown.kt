package io.fitplatform.backend.uitest

import io.fitplatform.backend.activity.ActivityImportService
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.friends.FriendRepository
import io.fitplatform.backend.friends.FriendRuns
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.backend.profile.ProfileService
import io.fitplatform.backend.streets.StreetsService
import io.fitplatform.backend.training.CalendarService
import io.fitplatform.backend.training.PlanService
import io.fitplatform.backend.training.ScheduledWorkoutService
import io.fitplatform.backend.training.matching.WorkoutMatchingService
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import org.springframework.context.ApplicationContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toKotlinLocalDate

/** A clock that can be put back, to live through the weeks before today. */
class TravelClock : Clock() {
    @Volatile var back: Duration = Duration.ZERO
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = Instant.now() - back
    fun goTo(at: Instant) { back = Duration.between(at, Instant.now()) }
}

/**
 * What the stores' pictures show (STORE=1): made-up people who run loops through the real streets of a city none of us
 * live in, a year for one of them, with a half marathon plan for the last weeks. The streets come from OpenStreetMap.
 */
class StoreTown(context: ApplicationContext, private val clock: TravelClock) {
    private val runs = context.getBean(ActivityImportService::class.java)
    private val streets = context.getBean(StreetsService::class.java)
    private val plans = context.getBean(PlanService::class.java)
    private val calendar = context.getBean(CalendarService::class.java)
    private val workouts = context.getBean(ScheduledWorkoutService::class.java)
    private val matching = context.getBean(WorkoutMatchingService::class.java)
    private val profiles = context.getBean(ProfileService::class.java)
    private val friends = context.getBean(FriendRepository::class.java)
    private val shown = context.getBean(FriendRuns::class.java)
    private val random = Random(7)
    private val today = LocalDate.now(ZONE)

    fun fill(me: UUID, others: List<Pair<UUID, Double>>) {
        profiles.update(me, profiles.get(me).version, UpdateProfileRequest("Robin", ZONE.id, UnitSystem.METRIC, kotlinx.datetime.LocalDate(1994, 5, 17), Sex.UNSPECIFIED, 174.0, 66.0, 189, 52, listOf(1, 5)))
        // The first run says which town it is; its streets are then looked up.
        run(me, today.minusDays(WEEKS * 7L), listOf(START, START.first + 0.004 to START.second, START), 2.8)
        // The public service is often busy: asked again after a while, whatever the server would wait.
        for (attempt in 1..10) {
            if (streets.of(me).status == StreetsStatus.READY) break
            if (attempt > 1) Thread.sleep(15_000)
            streets.lookUp(Instant.now().plus(Duration.ofDays(2)).toKotlinInstant())
        }
        check(streets.of(me).status == StreetsStatus.READY) { "The streets couldn't be looked up" }
        val loops = listOf(4_000, 5_500, 7_000, 8_500, 10_000, 12_000, 14_000, 16_500, 19_000).flatMap { m -> streets.routes(me, m).routes.map { decodePolyline(it.line) to it.meters } }
        fun loop(meters: Double, usual: Boolean) = loops.filter { abs(it.second - meters) < 1_400 }.ifEmpty { listOf(loops.minBy { abs(it.second - meters) }) }.let { if (usual) it.first() else it.random(random) }.first

        val planStart = today.minusDays(today.dayOfWeek.value - 1L).minusWeeks(PLAN_WEEKS)
        var day = today.minusDays(WEEKS * 7L - 2)
        while (day < planStart) {
            val month = 1 - abs(day.monthValue - 9) / 12.0
            if (day.dayOfWeek.value in setOf(2, 4, 7) && random.nextDouble() < 0.86) {
                val long = day.dayOfWeek.value == 7
                run(me, day, loop((if (long) 15_500 else 8_500) * month * random.nextDouble(0.75, 1.25), false), random.nextDouble(2.75, 3.2))
            }
            day = day.plusDays(1)
        }
        clock.goTo(planStart.atTime(7, 0).atZone(ZONE).toInstant())
        val race = planStart.plusWeeks(PLAN_WEEKS + 6).plusDays(6)
        val draft = plans.createDraft(me, CreatePlanDraftRequest(TrainingGoal.HALF_MARATHON, raceDate = race.toKotlinLocalDate(), runDaysPerWeek = 4, longRunDay = 7))
        plans.approve(me, UUID.fromString(draft.summary.id))
        while (day < today) {
            clock.goTo(day.atTime(21, 0).atZone(ZONE).toInstant())
            val planned = calendar.calendar(me, "$day", "$day").weeks.flatMap { it.days }.filter { "${it.date}" == "$day" }.flatMap { it.workouts }.firstOrNull { it.status == ScheduledWorkoutStatus.PLANNED }
            if (planned != null && random.nextDouble() < 0.93) {
                // Streets run on three days a month ago and not since: those are about to go.
                val old = Duration.between(day.atStartOfDay(), today.atStartOfDay()).toDays() in 26..29
                val done = run(me, day, loop((planned.estimate.durationSeconds ?: 3_000) * 2.95 + if (old) 2_500 else 0, true), random.nextDouble(2.9, 3.15))
                // Whatever was run that day was the day's workout.
                val id = UUID.fromString(planned.id)
                if (workouts.get(me, id).status == ScheduledWorkoutStatus.PLANNED) matching.match(me, id, MatchActivityRequest("$done"))
            }
            day = day.plusDays(1)
        }
        for ((id, mps) in others) {
            friends.join(me, id, Instant.now().minus(Duration.ofDays(40)).toKotlinInstant())
            shown.share(id, true, true)
            streets.share(id, true)
            for (ago in 27 downTo 1) if (random.nextDouble() < 0.42) run(id, today.minusDays(ago.toLong()), loop(random.nextDouble(4_000.0, 11_000.0), false), mps * random.nextDouble(0.95, 1.05))
        }
        // A round run on six days about a month ago and not since: its streets have lamps to show.
        val round = loops.minBy { abs(it.second - 5_500) }.first
        val ago = listOf(28L, 27, 25, 24, 22, 21)
        ago.forEach { run(me, today.minusDays(it), round, 3.0, hour = 7) }
        shown.share(me, true, true)
        clock.back = Duration.ZERO
        streets.share(me, true)
        // Ines follows until she is one run away from having one of them, so that one is the first to go.
        val left = TerritoryDto.DAYS - 1 - ago.last().toInt()
        for (day in ago) if (streets.of(me).territory?.loose.orEmpty().none { it.daysLeft == left && it.threat != null }) run(others[2].first, today.minusDays(day), round, 2.8, hour = 7)
    }

    private fun run(who: UUID, day: LocalDate, points: List<Pair<Double, Double>>, mps: Double, hour: Int = if (day.dayOfWeek.value > 5) 9 else 18): UUID {
        val start = day.atTime(LocalTime.of(hour, random.nextInt(60), random.nextInt(60))).atZone(ZONE).toInstant()
        val done = runs.import(who, "run.fit", FitFixtures.along(points, start, mps)).items.single()
        check(done.status == ImportStatus.IMPORTED) { "$day: $done" }
        return UUID.fromString(done.activityId)
    }

    private companion object {
        val ZONE: ZoneId = ZoneId.of("Europe/Copenhagen")
        val START = 55.6867 to 12.5633
        const val WEEKS = 50
        const val PLAN_WEEKS = 5L
    }
}
