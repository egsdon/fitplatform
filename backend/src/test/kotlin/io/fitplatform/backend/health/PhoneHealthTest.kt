package io.fitplatform.backend.health

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.api.health.HealthResultDto
import io.fitplatform.contracts.api.progress.ProgressDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

class PhoneHealthTest : IntegrationTest() {
    private val now = Clock.System.now()
    private fun run(id: String, ago: Int, meters: Double? = 5_000.0) = HealthActivityDto(id, Sport.RUNNING, now - ago.days, durationS = 1_800, distanceM = meters, avgHr = 150, device = "Apple Watch")

    @Test
    fun `days show where Garmin has nothing, and go when it is switched off`() {
        val token = register().accessToken
        val today = Clock.System.todayIn(TimeZone.UTC)
        perform(put(ApiPaths.ME_HEALTH, HealthRequest(listOf(HealthDayDto(today, sleepSeconds = 27_000, restingHr = 50, steps = 8_000, hrv = 9_999))), token)).decode<HealthResultDto>()
        val r = perform(get(ApiPaths.PROGRESS, token)).decode<ProgressDto>()
        assertEquals(27_000, r.recovery?.lastNight?.sleepSeconds)
        assertEquals(50, r.recovery?.restingHr)
        assertNull(r.recovery?.lastNight?.hrv, "a number no body has is left out")
        assertEquals(false, r.garminSourced)
        perform(delete(ApiPaths.ME_HEALTH, token))
        assertNull(perform(get(ApiPaths.PROGRESS, token)).decode<ProgressDto>().recovery)
    }

    @Test
    fun `an activity comes in once and not beside another`() {
        val token = register().accessToken
        perform(post(ApiPaths.ACTIVITIES, NewActivityRequest(Sport.RUNNING, now - 3.days, durationS = 1_800, distanceM = 5_000.0), token))
        fun send(vararg a: HealthActivityDto) = perform(put(ApiPaths.ME_HEALTH, HealthRequest(activities = a.toList()), token)).decode<HealthResultDto>().added
        assertEquals(1, send(run("a", 1), run("b", 3), run("c", 5, meters = null), run("d", 6, meters = 60_000.0), run("e", 200)))
        assertEquals(0, send(run("a", 1)))
        val mine = perform(get(ApiPaths.ACTIVITIES, token)).decode<ActivityPageDto>().items.single { it.source == ActivitySource.HEALTH }
        assertEquals("Apple Watch", mine.device?.manufacturer)
        perform(delete(ApiPaths.activity(mine.id), token))
        assertEquals(0, send(run("a", 1)), "deleted here, it stays away")
    }
}
