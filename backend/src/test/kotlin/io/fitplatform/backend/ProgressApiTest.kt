package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.progress.ProgressDto
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test

class ProgressApiTest : IntegrationTest() {
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    @Test
    fun `progress counts this week's run, estimates fitness from it, and takes 12, 26 or 52 weeks`() {
        val token = register().accessToken
        val empty = perform(get(ApiPaths.PROGRESS, token)).decode<ProgressDto>()
        assertEquals(today, empty.asOf)
        assertEquals(12, empty.weeks.size)
        assertTrue(empty.predictions.isEmpty() && "predictions" in empty.notes)
        assertFalse(empty.garminSourced)

        val start = java.time.LocalDate.parse(today.toString()).atTime(6, 0).toInstant(ZoneOffset.UTC)
        importFit(token, FitFixtures.activity(FitFixtures.Spec(start = start)))

        val p = perform(get("${ApiPaths.PROGRESS}?weeks=26", token)).decode<ProgressDto>()
        assertEquals(26, p.weeks.size)
        val week = p.weeks.last()
        assertEquals(1, week.runs)
        assertEquals(1560.0, week.seconds)
        assertEquals(5200.0, week.meters)
        assertEquals(1, p.consistency.currentStreakWeeks)
        assertEquals(4, p.predictions.size)
        assertTrue(p.predictionSource!!.startsWith("From your fastest"))
        assertTrue(p.vo2max.isNotEmpty())
        assertTrue(p.records.isNotEmpty())
        assertTrue(p.garminSourced, "a run from a Garmin watch went into these numbers")

        assertEquals(400, perform(get("${ApiPaths.PROGRESS}?weeks=7", token)).response.status)
        assertEquals(401, perform(get(ApiPaths.PROGRESS)).response.status)
    }

    @Test
    fun `progress from another maker's device doesn't credit Garmin`() {
        val token = register().accessToken
        val start = java.time.LocalDate.parse(today.toString()).atTime(6, 0).toInstant(ZoneOffset.UTC)
        importFit(token, FitFixtures.activity(FitFixtures.Spec(start = start, garmin = false)))

        val p = perform(get(ApiPaths.PROGRESS, token)).decode<ProgressDto>()
        assertEquals(1, p.weeks.last().runs)
        assertFalse(p.garminSourced)
    }
}
