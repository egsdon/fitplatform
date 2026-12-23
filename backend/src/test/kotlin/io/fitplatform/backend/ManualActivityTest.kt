package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.FriendsDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart

class ManualActivityTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private val at = Instant.fromEpochSeconds((Clock.System.now() - 5.hours).epochSeconds)
    private fun add(token: String, r: NewActivityRequest) = perform(post(ApiPaths.ACTIVITIES, r, token))
    private fun points(token: String) = perform(get(ApiPaths.FRIENDS, token)).decode<FriendsDto>().runners.single().points
    private fun upload(token: String, name: String, bytes: ByteArray) =
        perform(multipart(ApiPaths.ACTIVITIES_IMPORT).file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, name, "application/octet-stream", bytes)).header("Authorization", "Bearer $token")).decode<ImportResultDto>()

    @Test
    fun `one typed in is in the log and earns nothing`() {
        val token = register().accessToken
        val res = add(token, NewActivityRequest(Sport.RUNNING, at, 3600, 3000, 10_000.0, note = "Lent my watch"))
        assertEquals(201, res.response.status)
        val run = res.decode<ActivitySummaryDto>()
        assertEquals(ActivitySource.MANUAL, run.source)
        assertEquals("Lent my watch", run.note)
        assertEquals(10_000.0 / 3000, run.avgSpeedMps!!, 0.001)
        assertTrue(run.name.endsWith("Run"))
        assertEquals(200, perform(get(ApiPaths.activity(run.id), token)).response.status)
        assertEquals(0, points(token))
        add(token, NewActivityRequest(Sport.RUNNING, at + 600.seconds, 3600, 3000, 8_000.0)).problem(409)
        assertEquals(201, add(token, NewActivityRequest(Sport.STRENGTH, at, durationS = 2400)).response.status, "another sport, without a distance")
    }

    @Test
    fun `only what someone can have done`() {
        val token = register().accessToken
        val good = NewActivityRequest(Sport.RUNNING, at, 3600, 3000, 10_000.0)
        for (bad in listOf(good.copy(startAt = Clock.System.now() + 1.days), good.copy(durationS = 0), good.copy(distanceM = -5.0), good.copy(durationS = 600), good.copy(utcOffsetS = 90_000), good.copy(name = "x".repeat(101)))) {
            add(token, bad).problem(400)
        }
    }

    @Test
    fun `a recording takes the place of the one typed in`() {
        val token = register().accessToken
        val typed = add(token, NewActivityRequest(Sport.RUNNING, at, 0, 1500, 5_000.0)).decode<ActivitySummaryDto>().id
        val recorded = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = at.toJavaInstant())))
        assertEquals(listOf(recorded), perform(get(ApiPaths.ACTIVITIES, token)).decode<ActivityPageDto>().items.map { it.id })
        perform(get(ApiPaths.activity(typed), token)).problem(404)
        assertTrue(points(token) > 0)
    }

    private fun gpx(from: Instant, times: Boolean = true, head: String = "") = buildString {
        append("""<?xml version="1.0"?>$head<gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1" xmlns:x="http://www.garmin.com/xmlschemas/TrackPointExtension/v1"><trk><name>Loop</name><type>running</type><trkseg>""")
        // 3 m a second to the north.
        for (i in 0..600) append("""<trkpt lat="${10 + i * 3 / 111_195.0}" lon="20.0"><ele>100</ele>${if (times) "<time>${from + i.seconds}</time>" else ""}<extensions><x:TrackPointExtension><x:hr>150</x:hr></x:TrackPointExtension></extensions></trkpt>""")
        append("</trkseg></trk></gpx>")
    }.toByteArray()

    @Test
    fun `a GPX file brings the way, the splits and the heart, and no points`() {
        val token = register().accessToken
        val item = upload(token, "loop.gpx", gpx(at)).items.single()
        assertEquals(ImportStatus.IMPORTED, item.status, item.message)
        val run = perform(get(ApiPaths.activity(item.activityId!!), token)).decode<ActivityDetailDto>()
        assertEquals(ActivitySource.MANUAL, run.summary.source)
        assertEquals(1800.0, run.summary.distanceM!!, 5.0)
        assertEquals(3.0, run.summary.avgSpeedMps!!, 0.05)
        assertEquals(150, run.summary.avgHr)
        assertNotNull(run.summary.polyline)
        assertEquals(0, points(token))
        assertEquals(ImportStatus.DUPLICATE, upload(token, "again.gpx", gpx(at)).items.single().status)
        assertEquals(ImportStatus.FAILED, upload(token, "plan.gpx", gpx(at, times = false)).items.single().status)
        val outside = """<!DOCTYPE gpx [<!ENTITY e SYSTEM "file:///etc/passwd">]>"""
        assertEquals(1, upload(token, "odd.gpx", gpx(at - 1.days, head = outside)).items.size, "read without what it points at, or not at all")
    }

    @Test
    fun `a crash is kept for the admins, without more than fits`() {
        val me = register()
        val r = CrashReportRequest("ANDROID", "0.3.0", "Android 14", "Pixel 8", Clock.System.now(), "IllegalStateException", "at a.b(C.kt:1)\n" + "x".repeat(20_000))
        repeat(20) { assertEquals(204, perform(post(ApiPaths.CRASHES, r, me.accessToken)).response.status) }
        perform(post(ApiPaths.CRASHES, r, me.accessToken)).problem(429)
        val longest = jdbc.sql("select max(length(stack)) from crash_report where user_id = cast(:u as uuid)").param("u", me.userId).query(Int::class.java).single()
        assertEquals(CrashReportRequest.MAX_STACK, longest)
        assertNull(perform(get(ApiPaths.ACTIVITIES, me.accessToken)).decode<ActivityPageDto>().items.firstOrNull())
    }
}
