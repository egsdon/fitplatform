package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.domain.CalendarSnapshot
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Volume
import io.fitplatform.shared.home.EasyCard
import io.fitplatform.shared.home.HomeState
import io.fitplatform.shared.home.HomeViewModel
import io.fitplatform.shared.home.WeekDone
import io.fitplatform.shared.home.WeekTip
import io.fitplatform.shared.home.YearReady
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

@OptIn(ExperimentalCoroutinesApi::class)
class HomeCardsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_years_video_is_offered_around_new_year_only() {
        assertEquals(
            listOf(null, 2026, 2026, 2026, 2026, null),
            listOf("2026-12-27", "2026-12-28", "2026-12-31", "2027-01-01", "2027-01-10", "2027-01-11").map { YearReady.yearFor(LocalDate.parse(it)) },
        )
        val runs = (1..4).map { aRun("r$it", "2026-0$it-10T10:00:00Z").copy(polyline = "_p~iF~ps|U_ulLnnqC_mqNvxq`@") }
        val ready = YearReady.of(runs, TimeZone.UTC, LocalDate(2027, 1, 2))
        assertEquals(YearReady(2026, 22_400.0, 4), ready)
        assertNull(YearReady.of(runs.take(2), TimeZone.UTC, LocalDate(2027, 1, 2)), "too few for a video")
        assertNull(YearReady.of(runs, TimeZone.UTC, LocalDate(2027, 2, 2)))
    }

    @Test
    fun an_easy_day_has_a_card_and_every_card_comes_before_one_comes_again() {
        val day = LocalDate(2026, 12, 14)
        fun of(role: WorkoutRole?, status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED) =
            EasyCard.of(HomeState(day, week = week(day, workout("w", day, status).copy(role = role)), currentPlan = planSummary))
        assertEquals(false, of(WorkoutRole.EASY)!!.rest)
        assertEquals(of(WorkoutRole.EASY), of(WorkoutRole.EASY, ScheduledWorkoutStatus.COMPLETED), "the same all day")
        assertNull(of(WorkoutRole.EASY, ScheduledWorkoutStatus.SKIPPED))
        assertNull(of(WorkoutRole.LONG))
        assertNull(EasyCard.of(HomeState(day, week = week(day))), "no plan, no day of rest")
        for (rest in listOf(true, false)) {
            val deck = EasyCard.entries.filter { it.rest == rest }
            assertEquals(deck.toSet(), deck.indices.map { EasyCard.pick(day.plus(DatePeriod(days = it)), rest) }.toSet())
        }
    }

    private val last = LocalDate(2026, 12, 14)
    private val done = ScheduledWorkoutStatus.COMPLETED
    private fun tip(vararg w: Pair<WorkoutRole, ScheduledWorkoutStatus>, ran: Int = 20_000, today: LocalDate = LocalDate(2026, 12, 21)): WeekDone? {
        val week = week(last, *w.mapIndexed { i, (role, status) -> workout("w$i", LocalDate(2026, 12, 14 + i), status).copy(role = role) }.toTypedArray())
        return WeekDone.of(week.copy(planned = Volume(7000, 20_000, true), actual = Volume(7000, ran, true)), planSummary, today)
    }

    @Test
    fun a_finished_week_is_looked_back_on_until_wednesday_with_one_tip() {
        val all = tip(WorkoutRole.EASY to done, WorkoutRole.LONG to done)!!
        assertEquals(listOf(2, 2, 2), listOf(all.number, all.done, all.runs), "the plan's second week")
        assertEquals(WeekTip.ALL_DONE, all.tip)
        assertEquals(WeekTip.TOO_MUCH, tip(WorkoutRole.EASY to done, WorkoutRole.LONG to done, ran = 26_000)?.tip)
        assertEquals(WeekTip.LONG_RUN, tip(WorkoutRole.EASY to done, WorkoutRole.LONG to ScheduledWorkoutStatus.PLANNED)?.tip)
        assertEquals(WeekTip.MISSED, tip(WorkoutRole.EASY to ScheduledWorkoutStatus.SKIPPED, WorkoutRole.LONG to done)?.tip)
        assertNull(tip(WorkoutRole.EASY to done, today = LocalDate(2026, 12, 24)), "Thursday: old news")
        assertNull(tip(WorkoutRole.EASY to done, today = LocalDate(2026, 12, 28)), "another week since")
        assertNull(tip(), "nothing was planned")
        assertNull(WeekDone.of(week(last, workout("a", last, done)), planSummary.copy(status = PlanStatus.PAUSED), LocalDate(2026, 12, 21)))
    }

    @Test
    fun the_first_week_of_a_plan_to_come_is_fetched_even_when_it_is_far() = runTest {
        val start = LocalDate(2027, 1, 14)
        val first = week(LocalDate(2027, 1, 11), workout("first", start))
        val training = FakeTraining()
        training.server = { from, _ ->
            Outcome.Success(CalendarSnapshot(LocalDate(2026, 12, 23), planSummary.copy(startDate = start), if (from == start) listOf(first) else listOf(week(LocalDate(2026, 12, 21))), null))
        }
        val clock = object : Clock { override fun now() = Instant.parse("2026-12-23T10:00:00Z") }
        val vm = HomeViewModel(FakeProfiles(), training, FakeIntegrations(), FakeActivities(), clock)
        vm.refresh()
        assertEquals("first", vm.state.value.firstWeek?.days?.flatMap { it.workouts }?.single()?.id)
        vm.refresh()
        assertEquals(first, vm.state.value.firstWeek)
        training.server = { _, _ -> Outcome.Success(CalendarSnapshot(LocalDate(2026, 12, 23), null, listOf(week(LocalDate(2026, 12, 21))), null)) }
        vm.refresh()
        assertNull(vm.state.value.firstWeek, "the plan is gone")
    }
}
