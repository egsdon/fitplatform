package io.fitplatform.backend.training

import io.fitplatform.backend.training.HrZones
import com.garmin.fit.Decode
import com.garmin.fit.File
import com.garmin.fit.FitDecoder
import com.garmin.fit.FitMessages
import com.garmin.fit.Intensity
import com.garmin.fit.SubSport
import com.garmin.fit.WktStepDuration
import com.garmin.fit.WktStepTarget
import com.garmin.fit.WorkoutStepMesg
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.training.fit.WorkoutFitFile
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock

/** Workout files are read back with Garmin's own decoder, as a watch would. */
class WorkoutFitFileTest : IntegrationTest() {

    private fun step(duration: StepDuration, target: StepTarget = StepTarget.Open, intent: StepIntent = StepIntent.ACTIVE, notes: String? = null) =
        WorkoutStep.Single(intent, duration, target, notes)

    private fun workout(vararg steps: WorkoutStep, sport: Sport = Sport.RUNNING) = WorkoutDefinition(sport = sport, name = "Test", steps = steps.toList())

    private fun encode(definition: WorkoutDefinition, name: String = definition.name, maxHr: Int? = null, zones: HrZones? = null) =
        WorkoutFitFile.encode(definition, name, serial = 4_000_000_000, createdAt = Instant.parse("2026-12-20T10:00:00Z"), maxHr = maxHr, zones = zones)

    private fun read(bytes: ByteArray): FitMessages {
        assertTrue(Decode().checkFileIntegrity(bytes.inputStream()), "the file's size or checksum is wrong")
        return FitDecoder().decode(bytes.inputStream())
    }

    private fun WorkoutStepMesg.aim() = Triple(targetType, customTargetValueLow, customTargetValueHigh)

    @Test
    fun `intervals become steps and a repeat that points back at its first step`() {
        val file = read(
            encode(
                workout(
                    step(StepDuration.Distance(1500), StepTarget.HeartRateZone(2), StepIntent.WARMUP),
                    WorkoutStep.Repeat(
                        4,
                        listOf(
                            step(StepDuration.Distance(800), StepTarget.Pace(250, 10), notes = "Tall and relaxed"),
                            step(StepDuration.Time(90), intent = StepIntent.RECOVERY),
                        ),
                    ),
                    step(StepDuration.LapButton, intent = StepIntent.COOLDOWN),
                ),
                name = "22 Dec 4 × 800 m",
                maxHr = 190,
            ),
        )

        val id = file.fileIdMesgs.single()
        assertEquals(File.WORKOUT, id.type)
        assertEquals(4_000_000_000, id.serialNumber)
        val workout = file.workoutMesgs.single()
        assertEquals("22 Dec 4 × 800 m", workout.wktName)
        assertEquals(com.garmin.fit.Sport.RUNNING, workout.sport)
        assertEquals(5, workout.numValidSteps)

        val steps = file.workoutStepMesgs
        assertEquals(listOf(0, 1, 2, 3, 4), steps.map { it.messageIndex })
        assertEquals(listOf(Intensity.WARMUP, Intensity.ACTIVE, Intensity.RECOVERY, null, Intensity.COOLDOWN), steps.map { it.intensity })
        assertEquals(
            listOf(WktStepDuration.DISTANCE, WktStepDuration.DISTANCE, WktStepDuration.TIME, WktStepDuration.REPEAT_UNTIL_STEPS_CMPLT, WktStepDuration.OPEN),
            steps.map { it.durationType },
        )
        assertEquals(1500f, steps[0].durationDistance)
        assertEquals(800f, steps[1].durationDistance)
        assertEquals(90f, steps[2].durationTime)
        // Zone 2 of 190 bpm is 114 to 133 bpm, written with FIT's offset of 100.
        assertEquals(Triple(WktStepTarget.HEART_RATE, 214L, 233L), steps[0].aim())
        // 4:20 to 4:00 per km, in mm/s.
        assertEquals(Triple(WktStepTarget.SPEED, 3846L, 4167L), steps[1].aim())
        assertEquals("Tall and relaxed", steps[1].notes)
        assertEquals(WktStepTarget.OPEN, steps[2].targetType)
        assertEquals(1, steps[3].durationStep)
        assertEquals(4, steps[3].repeatSteps)
    }

    @Test
    fun `with Garmin's zones a zone is what the watch means by it`() {
        val zones = listOf(110, 130, 150, 165, 178)
        val twoAndFive = workout(step(StepDuration.Time(600), StepTarget.HeartRateZone(2)), step(StepDuration.Time(60), StepTarget.HeartRateZone(5)))
        assertEquals(
            listOf(Triple(WktStepTarget.HEART_RATE, 230L, 250L), Triple(WktStepTarget.HEART_RATE, 278L, 292L)),
            read(encode(twoAndFive, maxHr = 200, zones = HrZones(zones, 192))).workoutStepMesgs.map { it.aim() },
            "Garmin's floors, in beats per minute plus 100, and its own maximum",
        )
        assertEquals(298L, read(encode(twoAndFive, zones = HrZones(zones, null))).workoutStepMesgs[1].customTargetValueHigh, "zone 5 without a maximum")
    }

    @Test
    fun `every kind of ending and target has its value`() {
        val steps = read(
            encode(
                workout(
                    step(StepDuration.HeartRateBelow(120), StepTarget.HeartRate(100, 130)),
                    step(StepDuration.HeartRateAbove(150), StepTarget.Speed(2.5, 3.0)),
                    step(StepDuration.Time(60), StepTarget.Pace(300)), // no tolerance: ± 5 s/km
                    step(StepDuration.Time(60), StepTarget.Cadence(170, 180)),
                    step(StepDuration.Time(60), StepTarget.Power(200, 250)),
                    step(StepDuration.Time(60), StepTarget.HeartRateZone(5)), // no max heart rate: percent
                ),
            ),
        ).workoutStepMesgs
        assertEquals(WktStepDuration.HR_LESS_THAN to 220L, steps[0].durationType to steps[0].durationHr)
        assertEquals(WktStepDuration.HR_GREATER_THAN to 250L, steps[1].durationType to steps[1].durationHr)
        assertEquals(
            listOf(
                Triple(WktStepTarget.HEART_RATE, 200L, 230L),
                Triple(WktStepTarget.SPEED, 2500L, 3000L),
                Triple(WktStepTarget.SPEED, 3279L, 3390L),
                Triple(WktStepTarget.CADENCE, 170L, 180L),
                Triple(WktStepTarget.POWER, 1200L, 1250L),
                Triple(WktStepTarget.HEART_RATE, 90L, 100L),
            ),
            steps.map { it.aim() },
        )
        assertTrue(steps.all { it.targetValue == 0L }, "a range of its own, not one of the watch's zones")
    }

    @Test
    fun `a repeat inside a repeat is written out, and long text is cut to fit`() {
        val inner = WorkoutStep.Repeat(3, listOf(step(StepDuration.Time(30), notes = "ë".repeat(400)), step(StepDuration.Time(30))))
        val file = read(encode(workout(WorkoutStep.Repeat(40, listOf(inner, step(StepDuration.Time(120))))), name = "n".repeat(300)))
        val steps = file.workoutStepMesgs
        assertEquals(40 * 4, steps.size)
        assertEquals(steps.indices.toList(), steps.map { it.messageIndex })
        val repeats = steps.filter { it.durationType == WktStepDuration.REPEAT_UNTIL_STEPS_CMPLT }
        assertEquals(40, repeats.size)
        assertTrue(repeats.all { it.durationStep == it.messageIndex - 2L && it.repeatSteps == 3L })
        assertEquals("ë".repeat(125) + "…", steps[0].notes)
        assertEquals("n".repeat(251) + "…", file.workoutMesgs.single().wktName)
    }

    @Test
    fun `each sport is one that Garmin's devices show`() {
        fun sport(sport: Sport, duration: StepDuration = StepDuration.Time(60)) =
            read(encode(workout(step(duration), sport = sport))).workoutMesgs.single().let { it.sport to it.subSport }
        assertEquals(com.garmin.fit.Sport.CYCLING to null, sport(Sport.CYCLING))
        assertEquals(com.garmin.fit.Sport.SWIMMING to SubSport.LAP_SWIMMING, sport(Sport.SWIMMING))
        assertEquals(com.garmin.fit.Sport.TRAINING to SubSport.STRENGTH_TRAINING, sport(Sport.STRENGTH, StepDuration.Reps(12)))
        assertEquals(com.garmin.fit.Sport.GENERIC to null, sport(Sport.HIKING))
        assertFailsWith<IllegalArgumentException> { encode(workout(step(StepDuration.Time(60), StepTarget.HeartRateZone(2)), sport = Sport.SWIMMING)) }
    }

    @Test
    fun `the app downloads a workout's file, under its date and name`() {
        val token = register().accessToken
        val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade")) // the test users' time zone
        fun create(definition: WorkoutDefinition) =
            perform(post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, definition), token)).decode<ScheduledWorkoutDto>()

        val easy = create(workout(step(StepDuration.Time(1800))).copy(name = "Easy run, 30′"))
        val response = perform(get(ApiPaths.scheduledWorkoutFit(easy.id), token)).response
        assertEquals(200, response.status)
        assertEquals(WorkoutFitFile.MEDIA_TYPE, response.contentType)
        assertEquals("attachment; filename=\"$today-easy-run-30.fit\"", response.getHeader("Content-Disposition"))
        val file = read(response.contentAsByteArray)
        val month = today.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)
        assertEquals("${today.day} $month Easy run, 30′", file.workoutMesgs.single().wktName)
        // Downloaded again it's the same workout to the watch, not another one.
        val again = read(perform(get(ApiPaths.scheduledWorkoutFit(easy.id), token)).response.contentAsByteArray)
        assertEquals(file.fileIdMesgs.single().serialNumber, again.fileIdMesgs.single().serialNumber)

        perform(get(ApiPaths.scheduledWorkoutFit(easy.id), register().accessToken)).problem(404)
        val swim = create(workout(step(StepDuration.Distance(400), StepTarget.Pace(1200)), sport = Sport.SWIMMING))
        val problem = perform(get(ApiPaths.scheduledWorkoutFit(swim.id), token)).problem(400)
        assertEquals(ErrorCodes.VALIDATION_FAILED, problem.code)
        assertEquals("definition.steps[0].target", problem.fieldErrors.single().field)
    }
}
