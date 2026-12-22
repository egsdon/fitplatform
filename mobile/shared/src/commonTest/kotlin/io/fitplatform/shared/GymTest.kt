package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.WatchSetDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.gym.Gym
import io.fitplatform.shared.gym.GymDrafts
import io.fitplatform.shared.gym.GymEditViewModel
import io.fitplatform.shared.gym.GymFormat
import io.fitplatform.shared.gym.GymViewModel
import io.fitplatform.shared.gym.LiftBy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class GymTest {
    private class FakeGym(vararg sessions: GymSessionDto) : GymRepository {
        val logs = MutableStateFlow<List<GymSessionDto>?>(sessions.toList())
        var watch: Outcome<List<WatchSetDto>> = Outcome.Success(emptyList())
        var fail: AppError? = null
        val saved = mutableListOf<List<GymExerciseDto>>()
        override fun observe(): Flow<List<GymSessionDto>?> = logs
        override suspend fun refresh(): Outcome<Unit> = Outcome.Success(Unit)
        override suspend fun save(activityId: String, exercises: List<GymExerciseDto>): Outcome<Unit> {
            fail?.let { return Outcome.Failure(it) }
            saved += exercises
            return Outcome.Success(Unit)
        }
        override suspend fun watchSets(activityId: String) = watch
    }

    private val utc = TimeZone.UTC
    private fun set(reps: Int, kg: Double? = null) = GymSetDto(reps, kg)
    private fun session(id: String, at: String, vararg e: GymExerciseDto) = GymSessionDto(id, Instant.parse(at), e.toList())
    private fun gymDay(id: String, at: String) = aRun(id, at, Sport.STRENGTH)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_watchs_sets_in_a_row_become_one_exercise() {
        val draft = Gym.draft(listOf(WatchSetDto(35, 10, null, "Bench press"), WatchSetDto(30, 8, null, "Bench press"), WatchSetDto(33, 12), WatchSetDto(45), WatchSetDto(30, 9, null, "Bench press")))
        assertEquals(listOf("Bench press", null, "Bench press"), draft.map { it.name })
        assertEquals(listOf(set(10), set(8)), draft[0].sets)
        assertEquals(listOf(set(12), GymSetDto(seconds = 45)), draft[1].sets, "time only where nothing was counted")
    }

    @Test
    fun a_lift_grows_by_its_heaviest_set_of_each_session() {
        val sessions = listOf(
            session("b", "2026-12-10T17:00:00Z", GymExerciseDto("bench press", listOf(set(5, 65.0), set(8, 60.0))), GymExerciseDto("Pull-ups", listOf(set(9)))),
            session("a", "2026-12-03T17:00:00Z", GymExerciseDto("Bench press", listOf(set(10, 60.0), set(4, 70.0))), GymExerciseDto("Plank", listOf(GymSetDto(seconds = 60)))),
        )
        val lifts = Gym.lifts(sessions, utc)
        assertEquals(listOf("bench press", "Pull-ups", "Plank"), lifts.map { it.name })
        assertEquals(listOf(LiftBy.WEIGHT, LiftBy.REPS, LiftBy.TIME), lifts.map { it.by })
        assertEquals(listOf(70.0, 65.0), lifts[0].points.map { lifts[0].value(it) })
        assertEquals(set(4, 70.0), lifts[0].best.best)
        assertEquals(listOf(set(10, 60.0), set(4, 70.0)), Gym.lastTimes(sessions, Instant.parse("2026-12-10T17:00:00Z"))["bench press"], "before that day, not on it")
    }

    @Test
    fun weights_are_shown_and_picked_in_either_unit() {
        assertEquals(listOf("60", "62.5", "11.25", "0"), listOf(60.0, 62.5, 11.25, 0.0).map(GymFormat::number))
        assertEquals(62 to 50, GymFormat.onWheels(62.5, UnitSystem.METRIC))
        val kg = GymFormat.kg(135.5, UnitSystem.IMPERIAL)
        assertEquals(135 to 50, GymFormat.onWheels(kg, UnitSystem.IMPERIAL))
        assertEquals("135.5", GymFormat.number(GymFormat.shown(kg, UnitSystem.IMPERIAL)))
        assertEquals(0 to 0, GymFormat.onWheels(null, UnitSystem.METRIC))
    }

    @Test
    fun writing_a_session_down_starts_from_the_watch_and_is_kept_until_saved() = runTest {
        val gym = FakeGym(session("old", "2026-12-03T17:00:00Z", GymExerciseDto("Bench press", listOf(set(10, 60.0)))))
        gym.watch = Outcome.Success(listOf(WatchSetDto(35, 10, null, "Bench press"), WatchSetDto(35, 8, null, "Bench press"), WatchSetDto(35, 12), WatchSetDto(35, 11)))
        val activities = FakeActivities(gymDay("g", "2026-12-10T17:00:00Z"))
        val drafts = GymDrafts()
        fun open() = GymEditViewModel("g", gym, activities, YearProfiles(), drafts, utc)
        val vm = open()
        val (bench, unknown) = vm.state.value.exercises
        assertEquals(listOf(set(10, 60.0)), vm.state.value.lastTime(bench))
        assertTrue(vm.state.value.unnamed)

        // The first weight goes to the sets after it; changing it later changes that set alone.
        vm.setSet(bench.key, 0, set(10, 62.5))
        vm.setSet(bench.key, 1, set(8, 65.0))
        vm.addSet(bench.key)
        assertEquals(listOf(set(10, 62.5), set(8, 65.0), set(8, 65.0)), vm.state.value.exercises[0].sets)

        // The unknown ones were two exercises, the first of them still the bench press.
        val rest = vm.split(unknown.key, 1)
        vm.name(unknown.key, "Bench press")
        assertEquals(listOf("Bench press", null), vm.state.value.exercises.map { it.name })
        assertEquals(4, vm.state.value.exercises[0].sets.size)
        assertEquals(rest, vm.state.value.exercises[1].key)
        assertEquals(vm.state.value.exercises, open().state.value.exercises, "left and opened again")

        gym.fail = AppError.Network
        vm.save()
        assertFalse(vm.state.value.saved)
        assertTrue(vm.state.value.error != null && gym.saved.isEmpty())
        gym.fail = null
        vm.save()
        assertTrue(vm.state.value.saved)
        assertEquals(listOf("Bench press"), gym.saved.single().map { it.name }, "one without a name isn't saved")
        assertNull(drafts["g"])
    }

    @Test
    fun the_gym_page_counts_sessions_and_knows_which_are_written_down() = runTest {
        val gym = FakeGym(session("a", "2026-12-03T17:00:00Z", GymExerciseDto("Squats", listOf(set(5, 80.0)))))
        val activities = FakeActivities(gymDay("b", "2026-12-10T17:00:00Z"), gymDay("a", "2026-12-03T17:00:00Z"), gymDay("c", "2025-12-30T17:00:00Z"), gymDay("d", "2026-10-01T17:00:00Z"))
        val now = object : Clock { override fun now() = Instant.parse("2026-12-22T12:00:00Z") }
        val s = GymViewModel(gym, activities, YearProfiles(), now, utc, Dispatchers.Main).state.value
        assertEquals(3, s.thisYear)
        assertEquals(listOf(1, 0, 2), s.months.takeLast(3).map { it.times })
        assertEquals(listOf("b" to false, "a" to true, "d" to false, "c" to false), s.latest.map { (a, log) -> a.id to (log != null) })
        assertEquals("Squats", s.lifts.single().name)
    }
}
