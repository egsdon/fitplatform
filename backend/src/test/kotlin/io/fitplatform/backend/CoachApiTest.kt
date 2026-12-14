package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class CoachApiTest : IntegrationTest() {
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    @Test
    fun `the snapshot tells measured, calculated, entered and missing apart`() {
        val token = register().accessToken

        // Nothing known yet: missing, with reasons, and nothing made up.
        val empty = perform(get(ApiPaths.COACH_SNAPSHOT, token)).decode<AthleteSnapshotDto>()
        assertEquals(today, empty.asOf)
        assertEquals(Provenance.MISSING, empty.heart.maxHr.provenance)
        assertEquals(Provenance.MISSING, empty.running.vo2maxEstimate.provenance)
        assertTrue(empty.missing.any { it.path == "heart.maxHr" })

        // A max heart rate you type in, then a run today.
        val profile = perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>()
        val update = UpdateProfileRequest(
            profile.displayName, profile.timezone, profile.unitSystem, profile.birthDate, profile.sex, profile.heightCm,
            profile.weightKg, maxHr = 190, restingHr = null, preferredRestDays = profile.preferredRestDays,
        )
        assertEquals(200, perform(put(ApiPaths.ME_PROFILE, update, token).header("If-Match", "\"${profile.version}\"")).response.status)
        val start = java.time.LocalDate.parse(today.toString()).atTime(6, 0).toInstant(ZoneOffset.UTC)
        val run = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = start)))

        val s = perform(get(ApiPaths.COACH_SNAPSHOT, token)).decode<AthleteSnapshotDto>()
        assertEquals(SnapshotFact(190.0, Provenance.USER_ENTERED), s.heart.maxHr)
        assertEquals(5, s.heart.zones.size)

        // This week's run: timer time and distance as recorded.
        val week = s.running.weeks.last()
        assertEquals(SnapshotFact(1.0, Provenance.MEASURED, activityIds = listOf(run)), week.runs)
        assertEquals(1560.0, week.seconds.value)
        assertEquals(5200.0, week.meters.value)
        assertEquals(Provenance.MEASURED, s.running.longestRunMeters.provenance)
        assertEquals(listOf(run), s.running.longestRunMeters.activityIds)

        // Fitness from the run's fastest 5 km, named as a calculation from that run.
        assertEquals(Provenance.CALCULATED, s.running.vo2maxEstimate.provenance)
        assertEquals("daniels-gilbert", s.running.vo2maxEstimate.method)
        assertEquals(listOf(run), s.running.vo2maxEstimate.activityIds)
        assertNotNull(s.running.thresholdPaceSecondsPerKm.value)
        assertEquals(Provenance.MISSING, s.running.vo2maxDevice.provenance)

        // Load from heart rate, now that max heart rate is known; one day of it.
        assertEquals(Provenance.CALCULATED, s.load.fitness.provenance)
        assertTrue(s.load.fitness.note!!.contains("still building up"))
        assertTrue((s.load.weekly.last().value ?: 0.0) > 0)

        assertEquals(EffortType.KM_5, s.records.single { it.type == EffortType.KM_5 }.type)
        assertTrue(s.missing.none { it.path == "heart.maxHr" || it.path == "running.vo2maxEstimate" })
        assertTrue(s.missing.any { it.path == "heart.lactateThresholdHr" })
    }

    @Test
    fun `the snapshot is only for you`() {
        assertEquals(401, perform(get(ApiPaths.COACH_SNAPSHOT)).response.status)
    }
}
