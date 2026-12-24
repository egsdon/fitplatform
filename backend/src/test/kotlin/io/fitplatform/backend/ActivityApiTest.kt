package io.fitplatform.backend

import com.garmin.fit.Sport as FitSport
import com.garmin.fit.SubSport
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.RecordsDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.garminAttribution
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.sync.SyncChangesDto
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders

class ActivityApiTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    private val run = FitFixtures.activity()
    private val ride = FitFixtures.activity(
        FitFixtures.Spec(
            start = Instant.parse("2026-12-03T16:00:00Z"), sport = FitSport.CYCLING, speedMps = 8.0, distanceM = 12_000.0,
            pauseAtM = null, gps = false, cadence = 90, fractionalCadence = null, power = 210,
        ),
    )
    private val walk = FitFixtures.activity(
        FitFixtures.Spec(start = Instant.parse("2026-12-05T09:00:00Z"), sport = FitSport.WALKING, speedMps = 1.25, distanceM = 2000.0, pauseAtM = null),
    )

    @Test
    fun `an imported strength session has a time and heart rate, and no distance or moving time`() {
        val token = register().accessToken
        val result = importOk(token, "strength.fit", FitFixtures.strengthSession())
        val id = assertNotNull(result.items.single().activityId)

        val detail = perform(get(ApiPaths.activity(id), token)).decode<ActivityDetailDto>()
        with(detail.summary) {
            assertEquals(Sport.STRENGTH, sport)
            assertEquals(2400.0, elapsedS)
            assertEquals(119, avgHr)
            assertNull(distanceM)
            assertNull(movingS)
        }
    }

    @Test
    fun `an imported run reads back with splits, best efforts and where each number came from`() {
        val token = register().accessToken
        setMaxHr(token, 190)
        val result = importOk(token, "morning.fit", run)
        assertEquals(1, result.imported)
        val id = assertNotNull(result.items.single().activityId)

        val detail = perform(get(ApiPaths.activity(id), token)).decode<ActivityDetailDto>()
        with(detail.summary) {
            assertEquals("Morning Run", name) // 07:30 local
            assertEquals(Sport.RUNNING, sport)
            assertEquals(3600, utcOffsetS)
            assertEquals(1621.0, elapsedS)
            assertEquals(1560.0, movingS)
            assertEquals(5200.0, distanceM!!, 0.01)
            assertEquals(91.5, trainingLoad?.value)
            assertEquals(MetricSource.CALCULATED, trainingLoad?.source)
            assertEquals("edwards-trimp", trainingLoad?.method)
            assertNotNull(polyline)
        }
        assertEquals(85.0, detail.deviceTrainingLoad?.value)
        assertEquals(MetricSource.DEVICE, detail.deviceTrainingLoad?.source)
        assertEquals(CadenceUnit.STEPS_PER_MIN, detail.cadenceUnit)
        assertEquals(171.0, detail.avgCadence!!, 0.01)
        assertEquals(1560.0, detail.timerS)
        assertEquals(2, detail.laps.size)
        assertEquals(6, detail.splitsKm.size)
        assertEquals(361.0, detail.splitsKm[2].elapsedS, 0.2)
        assertEquals(4, detail.splitsMile.size)
        val km = detail.bestEfforts.single { it.type == EffortType.KM_1 }
        assertEquals(300.0, km.elapsedS, 0.2)
        assertEquals(1, km.prRank)
        assertEquals("19.21", detail.device?.softwareVersion)
        assertEquals(44.8, detail.startLat!!, 1e-6)
        assertTrue(StreamMetric.LAT in detail.availableStreams && StreamMetric.CADENCE in detail.availableStreams)
        assertFalse(StreamMetric.POWER in detail.availableStreams)

        // The original file is kept, byte for byte.
        val key = jdbc.sql("select fit_file_key from activity where id = :id").param("id", UUID.fromString(id))
            .query(String::class.java).single()
        assertTrue(Files.readAllBytes(storageDir.resolve(key)).contentEquals(run))
    }

    @Test
    fun `a name, a note and photos are kept, reach other phones, and go with the activity`() {
        val tokens = register()
        val token = tokens.accessToken
        val id = importOk(token, "run.fit", run).items.single().activityId!!
        val since = perform(get(ApiPaths.SYNC_CHANGES, token)).decode<SyncChangesDto>().nextSince
        fun add(jpeg: ByteArray, to: String = id, by: String = token) = perform(
            MockMvcRequestBuilders.multipart(ApiPaths.activityPhotos(to))
                .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "p.jpg", "image/jpeg", jpeg)).header("Authorization", "Bearer $by"),
        )
        fun file(photo: String) = storageDir.resolve("activity-photo/${tokens.userId}/$photo.jpg")

        val changed = perform(put(ApiPaths.activity(id), ActivityChangeRequest(" Snow run ", " Cold hands. "), token)).decode<ActivitySummaryDto>()
        assertEquals("Snow run" to "Cold hands.", changed.name to changed.note)
        assertEquals("note", perform(put(ApiPaths.activity(id), ActivityChangeRequest("x", "n".repeat(1001)), token)).problem(400).fieldErrors.single().field)

        val first = testJpeg(40)
        val one = add(first).decode<ActivitySummaryDto>().photos.single()
        val both = add(testJpeg(50)).decode<ActivitySummaryDto>().photos
        assertEquals(one, both.first())
        assertTrue(perform(get(ApiPaths.activityPhoto(id, one), token)).response.contentAsByteArray.contentEquals(first))
        val synced = perform(get(ApiPaths.SYNC_CHANGES, token).param("since", "$since")).decode<SyncChangesDto>().changes.single().activity!!
        assertEquals("Cold hands." to both, synced.note to synced.photos)

        // Nobody else's to see, add to or change.
        val other = register().accessToken
        perform(get(ApiPaths.activityPhoto(id, one), other)).problem(404)
        add(first, by = other).problem(404)
        perform(put(ApiPaths.activity(id), ActivityChangeRequest("Mine"), other)).problem(404)

        val left = perform(MockMvcRequestBuilders.delete(ApiPaths.activityPhoto(id, one)).header("Authorization", "Bearer $token")).decode<ActivitySummaryDto>()
        assertEquals(both.drop(1), left.photos)
        assertFalse(Files.exists(file(one)))
        repeat(5) { add(first).decode<ActivitySummaryDto>() }
        add(first).problem(409)
        assertNull(perform(put(ApiPaths.activity(id), ActivityChangeRequest("Run", " "), token)).decode<ActivitySummaryDto>().note)

        assertTrue(Files.exists(file(both.last())))
        perform(MockMvcRequestBuilders.delete(ApiPaths.activity(id)).header("Authorization", "Bearer $token"))
        assertFalse(Files.exists(file(both.last())))
    }

    @Test
    fun `training load stays empty until the profile has a max heart rate`() {
        val token = register().accessToken
        val id = importOk(token, "run.fit", run).items.single().activityId!!
        val detail = perform(get(ApiPaths.activity(id), token)).decode<ActivityDetailDto>()
        assertNull(detail.summary.trainingLoad)
        assertEquals(85.0, detail.deviceTrainingLoad?.value) // the watch's own number is still shown
    }

    @Test
    fun `the same file twice, or the same workout recorded twice, is imported once`() {
        val token = register().accessToken
        val id = importOk(token, "run.fit", run).items.single().activityId

        val again = importOk(token, "run-copy.fit", run).items.single()
        assertEquals(ImportStatus.DUPLICATE, again.status)
        assertEquals(id, again.activityId)

        val otherRecording = FitFixtures.activity(FitFixtures.Spec(hrBefore = 141)) // different bytes, same start
        val sameStart = importOk(token, "from-phone.fit", otherRecording).items.single()
        assertEquals(ImportStatus.DUPLICATE, sameStart.status)
        assertEquals(id, sameStart.activityId)
        assertContains(sameStart.message!!, "same time")

        val listed = perform(get(ApiPaths.ACTIVITIES, token)).decode<ActivityPageDto>().items.single()
        assertEquals("Garmin Forerunner 965", listed.garminAttribution, "the list names the Garmin device it came from")
    }

    @Test
    fun `a ZIP imports every FIT file in it, including ZIPs inside it, and reports the rest`() {
        val token = register().accessToken
        val damaged = run.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val archive = zip(
            "export/run.fit" to run,
            "export/notes.txt" to "not a fit file".toByteArray(),
            "export/part2.zip" to zip("ride.fit" to ride, "walk.fit" to walk),
            "export/workout.fit" to FitFixtures.workoutFile(),
            "export/broken.fit" to damaged,
        )
        val result = importOk(token, "garmin-export.zip", archive)
        assertEquals(3, result.imported)
        assertEquals(2, result.failed)
        assertEquals(1, result.skipped)
        assertEquals(0, result.duplicates)
        val byName = result.items.associateBy { it.fileName }
        assertEquals(ImportStatus.IMPORTED, byName.getValue("export/part2.zip/ride.fit").status)
        assertContains(byName.getValue("export/workout.fit").message!!, "not an activity")
        assertContains(byName.getValue("export/broken.fit").message!!, "damaged")
    }

    @Test
    fun `a file in a ZIP that no activity is as large as is skipped, but not a ZIP that large`() {
        val token = register().accessToken
        val huge = 33 * 1024 * 1024
        val inside = zip("noise.bin" to Random(1).nextBytes(huge), "walk.fit" to walk)
        val result = importOk(token, "export.zip", zip("zeros.fit" to run.copyOf(huge), "part.zip" to inside, "run.fit" to run))
        assertEquals(listOf("part.zip/walk.fit", "run.fit"), result.items.map { it.fileName })
        assertEquals(listOf(2, 0, 2), listOf(result.imported, result.failed, result.skipped))
    }

    @Test
    fun `a ZIP that unpacks to far more than it is stops at the limit`() {
        val token = register().accessToken
        val zeros = ByteArray(200 * 1024 * 1024)
        for (name in listOf("bin", "folder/")) {
            val problem = upload(token, "bomb.zip", zip("one.zip" to zip(*Array(6) { "$it.$name" to zeros }))).problem(422)
            assertContains(problem.detail!!, "unpacks to more than", message = name)
        }
    }

    @Test
    fun `the list is newest first, filters by sport and date, and pages with a cursor`() {
        val token = register().accessToken
        importOk(token, "all.zip", zip("run.fit" to run, "ride.fit" to ride, "walk.fit" to walk))

        val all = perform(get(ApiPaths.ACTIVITIES, token)).decode<ActivityPageDto>()
        assertEquals(listOf(Sport.WALKING, Sport.CYCLING, Sport.RUNNING), all.items.map { it.sport })
        assertNull(all.nextCursor)
        assertNull(all.items[1].polyline) // the ride has no GPS

        assertEquals(listOf(Sport.CYCLING), list(token, "sport=CYCLING").items.map { it.sport })
        assertEquals(2, list(token, "from=2026-12-02T00:00:00Z").items.size)
        assertEquals(1, list(token, "from=2026-12-02T00:00:00Z&to=2026-12-04T00:00:00Z").items.size)

        val seen = mutableListOf<Sport>()
        var cursor: String? = null
        do {
            val page = list(token, "limit=1" + (cursor?.let { "&cursor=$it" } ?: ""))
            assertEquals(1, page.items.size)
            seen += page.items.single().sport
            cursor = page.nextCursor
        } while (cursor != null)
        assertEquals(listOf(Sport.WALKING, Sport.CYCLING, Sport.RUNNING), seen)

        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.ACTIVITIES}?cursor=nonsense", token)).problem(400).code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.ACTIVITIES}?limit=0", token)).problem(400).code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.ACTIVITIES}?sport=ROWING", token)).problem(400).code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.ACTIVITIES}?from=yesterday", token)).problem(400).code)
    }

    @Test
    fun `streams are time-aligned and reduced to maxPoints`() {
        val token = register().accessToken
        val id = importOk(token, "run.fit", run).items.single().activityId!!

        val reduced = perform(get("${ApiPaths.activityStreams(id)}?maxPoints=100", token)).decode<ActivityStreamsDto>()
        assertEquals(1562, reduced.originalSampleCount)
        assertEquals(CadenceUnit.STEPS_PER_MIN, reduced.cadenceUnit)
        assertTrue(reduced.streams.values.all { it.size == 100 })
        assertEquals(0.0, reduced.streams.getValue(StreamMetric.TIME_OFFSET).first()!!, 10.0)

        val some = perform(get("${ApiPaths.activityStreams(id)}?metrics=hr,altitude", token)).decode<ActivityStreamsDto>()
        assertEquals(setOf(StreamMetric.TIME_OFFSET, StreamMetric.HR, StreamMetric.ALTITUDE), some.streams.keys)
        assertEquals(1000, some.streams.getValue(StreamMetric.HR).size) // the default maxPoints
    }

    @Test
    fun `stream requests are validated`() {
        val token = register().accessToken
        val id = importOk(token, "run.fit", run).items.single().activityId!!
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.activityStreams(id)}?metrics=FOO", token)).problem(400).code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get("${ApiPaths.activityStreams(id)}?maxPoints=5", token)).problem(400).code)
        val full = perform(get("${ApiPaths.activityStreams(id)}?maxPoints=5000", token)).decode<ActivityStreamsDto>()
        assertEquals(1562, full.streams.getValue(StreamMetric.HR).size)
        assertEquals(140.0, full.streams.getValue(StreamMetric.HR)[0]) // below maxPoints: the recorded samples, unchanged
        assertEquals(811.0, full.streams.getValue(StreamMetric.TIME_OFFSET)[751])
    }

    @Test
    fun `activities are private to their owner`() {
        val owner = register().accessToken
        val stranger = register().accessToken
        val id = importOk(owner, "run.fit", run).items.single().activityId!!

        assertEquals(ErrorCodes.NOT_FOUND, perform(get(ApiPaths.activity(id), stranger)).problem(404).code)
        perform(get(ApiPaths.activityStreams(id), stranger)).problem(404)
        perform(MockMvcRequestBuilders.delete(ApiPaths.activity(id)).bearer(stranger)).problem(404)
        assertTrue(perform(get(ApiPaths.ACTIVITIES, stranger)).decode<ActivityPageDto>().items.isEmpty())
        assertTrue(perform(get(ApiPaths.ME_RECORDS, stranger)).decode<RecordsDto>().bestEfforts.isEmpty())
        perform(get(ApiPaths.activity("not-a-uuid"), owner)).problem(404)

        // The stranger importing the same file gets their own copy, not the owner's.
        val theirs = importOk(stranger, "run.fit", run).items.single()
        assertEquals(ImportStatus.IMPORTED, theirs.status)
    }

    @Test
    fun `deleting removes the activity and its file, updates records, and allows importing it again`() {
        val token = register().accessToken
        val fast = FitFixtures.activity(
            FitFixtures.Spec(start = Instant.parse("2026-12-07T06:30:00Z"), speedMps = 4.0, distanceM = 8000.0, pauseAtM = null),
        )
        val runId = importOk(token, "run.fit", run).items.single().activityId!!
        val fastId = importOk(token, "fast.fit", fast).items.single().activityId!!

        val before = perform(get(ApiPaths.ME_RECORDS, token)).decode<RecordsDto>()
        assertEquals(250.0, before.bestEfforts.single { it.type == EffortType.KM_1 }.elapsedS, 0.2)
        assertEquals(fastId, before.bestEfforts.single { it.type == EffortType.KM_5 }.activityId)
        assertEquals(8000.0, before.longestRun!!.distanceM, 0.01)
        assertEquals(2, kmRank(token, runId))

        val key = jdbc.sql("select fit_file_key from activity where id = :id").param("id", UUID.fromString(fastId))
            .query(String::class.java).single()
        val deleted = perform(MockMvcRequestBuilders.delete(ApiPaths.activity(fastId)).bearer(token))
        assertEquals(204, deleted.response.status)
        perform(get(ApiPaths.activity(fastId), token)).problem(404)
        assertFalse(Files.exists(storageDir.resolve(key)))
        // What stays is a marker for sync: no route, place, name, file or measurements.
        val left = jdbc.sql(
            """
            select concat_ws(',', nullif(name, ''), fit_file_key, original_file_name, start_lat, start_lng, polyline,
                distance_m, elapsed_s, avg_hr, max_hr, splits_km, device_product) from activity where id = :id
            """,
        ).param("id", UUID.fromString(fastId)).query(String::class.java).single()
        assertEquals("", left)
        for (table in listOf("activity_lap", "activity_stream", "activity_best_effort")) {
            assertEquals(0, jdbc.sql("select count(*) from $table where activity_id = :id").param("id", UUID.fromString(fastId)).query(Int::class.java).single())
        }
        perform(MockMvcRequestBuilders.delete(ApiPaths.activity(fastId)).bearer(token)).problem(404)

        val after = perform(get(ApiPaths.ME_RECORDS, token)).decode<RecordsDto>()
        assertEquals(300.0, after.bestEfforts.single { it.type == EffortType.KM_1 }.elapsedS, 0.2)
        assertEquals(runId, after.longestRun!!.activityId)
        assertEquals(1, kmRank(token, runId))

        val again = importOk(token, "fast.fit", fast).items.single()
        assertEquals(ImportStatus.IMPORTED, again.status)
        assertTrue(again.activityId != fastId)
    }

    @Test
    fun `runs on a treadmill or without GPS hold no records, however fast or long`() {
        val token = register().accessToken
        fun faster(day: Int, subSport: SubSport, gps: Boolean) = FitFixtures.activity(
            FitFixtures.Spec(start = Instant.parse("2026-12-0${day}T06:30:00Z"), subSport = subSport, gps = gps, speedMps = 5.0, distanceM = 12_000.0, pauseAtM = null),
        )
        val outside = importOk(token, "run.fit", run).items.single().activityId!!
        val others = listOf(
            faster(2, SubSport.TREADMILL, gps = false),
            faster(3, SubSport.INDOOR_RUNNING, gps = false),
            faster(4, SubSport.GENERIC, gps = false), // started as an outdoor run, with the GPS off
            faster(5, SubSport.TREADMILL, gps = true), // some watches keep the gym's position
        ).mapIndexed { i, f -> importOk(token, "other$i.fit", f).items.single().activityId!! }

        val records = perform(get(ApiPaths.ME_RECORDS, token)).decode<RecordsDto>()
        assertEquals(setOf(outside), records.bestEfforts.map { it.activityId }.toSet())
        assertEquals(listOf(EffortType.KM_1, EffortType.MILE_1, EffortType.KM_5), records.bestEfforts.map { it.type })
        assertEquals(outside, records.longestRun!!.activityId)
        assertEquals(1, kmRank(token, outside))
        for (id in others) {
            val detail = perform(get(ApiPaths.activity(id), token)).decode<ActivityDetailDto>()
            assertEquals(200.0, detail.bestEfforts.single { it.type == EffortType.KM_1 }.elapsedS, 0.2, "still on the run itself")
            assertTrue(detail.bestEfforts.all { it.prRank == null })
        }
    }

    @Test
    fun `sync sends imports and deletions in order and resumes from any point`() {
        val token = register().accessToken
        val empty = sync(token, 0)
        assertEquals(SyncChangesDto(emptyList(), 0, false), empty)

        val ids = importOk(token, "two.zip", zip("run.fit" to run, "ride.fit" to ride)).items.map { it.activityId!! }
        val first = sync(token, 0)
        assertEquals(ids.toSet(), first.changes.map { it.id }.toSet())
        assertTrue(first.changes.all { it.op == SyncOp.UPSERT && it.activity?.id == it.id && it.entityType == SyncEntityType.ACTIVITY })
        assertTrue(first.nextSince > 0)
        assertEquals(SyncChangesDto(emptyList(), first.nextSince, false), sync(token, first.nextSince))

        val runId = ids[0]
        assertEquals(204, perform(MockMvcRequestBuilders.delete(ApiPaths.activity(runId)).bearer(token)).response.status)
        val afterDelete = sync(token, first.nextSince)
        assertEquals(listOf(SyncOp.DELETE), afterDelete.changes.map { it.op })
        assertEquals(runId, afterDelete.changes.single().id)
        assertNull(afterDelete.changes.single().activity)

        // A new device starts from 0 and never hears about the deleted run.
        assertEquals(listOf(ids[1]), sync(token, 0).changes.map { it.id })

        val walkId = importOk(token, "walk.fit", walk).items.single().activityId
        val seen = mutableListOf<String>()
        var since = 0L
        do {
            val page = sync(token, since, limit = 1)
            seen += page.changes.map { it.id }
            since = page.nextSince
        } while (page.hasMore)
        // Oldest change first. Past the first page, the run's deletion is sent too: deleting what a device
        // never had is a no-op, and the server can't know which pages a device already applied.
        assertEquals(listOf(ids[1], runId, walkId), seen)
    }

    @Test
    fun `sync shows only your own changes and validates its parameters`() {
        val owner = register().accessToken
        val stranger = register().accessToken
        importOk(owner, "run.fit", run)
        assertTrue(sync(stranger, 0).changes.isEmpty())
        perform(get("${ApiPaths.SYNC_CHANGES}?since=-1", owner)).problem(400)
        perform(get("${ApiPaths.SYNC_CHANGES}?limit=0", owner)).problem(400)
        perform(get("${ApiPaths.SYNC_CHANGES}?since=abc", owner)).problem(400)
        perform(get(ApiPaths.SYNC_CHANGES)).problem(401)
    }

    private fun sync(token: String, since: Long, limit: Int? = null): SyncChangesDto {
        val res = perform(get("${ApiPaths.SYNC_CHANGES}?since=$since" + (limit?.let { "&limit=$it" } ?: ""), token))
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    @Test
    fun `uploads that are not FIT or ZIP, or have no file, are refused`() {
        val token = register().accessToken
        assertEquals(ErrorCodes.UNSUPPORTED_FILE, upload(token, "notes.txt", "hello".toByteArray()).problem(422).code)
        assertEquals(ErrorCodes.UNSUPPORTED_FILE, upload(token, "empty.zip", zip("a.txt" to "x".toByteArray())).problem(422).code)
        perform(MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT).param("x", "y").bearer(token)).problem(400)
        upload(null, "run.fit", run).problem(401)
    }

    // Spring 7: the multipart builder is not a MockHttpServletRequestBuilder, so the shared helper does not apply.
    private fun MockMultipartHttpServletRequestBuilder.bearer(token: String?) =
        apply { if (token != null) header("Authorization", "Bearer $token") }

    private fun kmRank(token: String, id: String) =
        perform(get(ApiPaths.activity(id), token)).decode<ActivityDetailDto>().bestEfforts.single { it.type == EffortType.KM_1 }.prRank

    private fun list(token: String, query: String) = perform(get("${ApiPaths.ACTIVITIES}?$query", token)).decode<ActivityPageDto>()

    private fun upload(token: String?, name: String, bytes: ByteArray): MvcResult = perform(
        MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT)
            .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, name, "application/octet-stream", bytes))
            .bearer(token),
    )

    private fun importOk(token: String, name: String, bytes: ByteArray): ImportResultDto {
        val res = upload(token, name, bytes)
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun setMaxHr(token: String, maxHr: Int) {
        val p = perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>()
        val update = UpdateProfileRequest(
            p.displayName, p.timezone, p.unitSystem, p.birthDate, p.sex, p.heightCm, p.weightKg, maxHr, p.restingHr, p.preferredRestDays,
        )
        val res = perform(put(ApiPaths.ME_PROFILE, update, token).header("If-Match", "\"${p.version}\""))
        assertEquals(200, res.response.status, res.response.contentAsString)
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
