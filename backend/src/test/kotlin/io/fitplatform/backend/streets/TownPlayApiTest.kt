package io.fitplatform.backend.streets

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.backend.post
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.streets.SegmentRequest
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownPlayDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaInstant
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class TownPlayApiTest : IntegrationTest() {
    @Autowired private lateinit var service: StreetsService
    @Autowired private lateinit var jdbc: JdbcClient

    private fun play(token: String) = perform(get(ApiPaths.STREETS_PLAY, token)).decode<TownPlayDto>()
    private fun share(token: String) = perform(put(ApiPaths.STREETS_SHARING, StreetSharingRequest(true), token))
    private fun runAgo(token: String, minutes: Int, mps: Double = 10.0 / 3) =
        importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (Clock.System.now() - minutes.minutes).toJavaInstant(), speedMps = mps, pauseAtM = null)))

    @Test
    fun `a segment lists the best time of everyone who plays`() {
        jdbc.sql("delete from town_streets").update()
        jdbc.sql("update user_profile set share_streets = false").update() // others' tests run in the same town
        val a = register(displayName = "Ana").accessToken
        val b = register(displayName = "Ben").accessToken
        val c = register(displayName = "Cleo").accessToken
        assertEquals(TownPlayDto(), play(a))
        val run = runAgo(a, 60)
        assertNull(play(a).town, "its streets aren't here yet")
        perform(get(ApiPaths.STREETS, a))
        service.lookUp(Clock.System.now() + 1.minutes)
        assertEquals(StreetsStatus.READY, perform(get(ApiPaths.STREETS, a)).decode<TownStreetsDto>().status)

        fun pick(token: String, id: String, from: Int, to: Int) = perform(post(ApiPaths.STREET_SEGMENTS, SegmentRequest(id, from, to), token))
        pick(a, run, 600, 900).problem(422) // doesn't play
        share(a)
        pick(b, run, 600, 900).problem(404)
        pick(a, run, 600, 620).problem(400)
        pick(a, run, 0, 600).problem(422) // her door
        val mine = pick(a, run, 600, 900).decode<TownPlayDto>().segments.single()
        assertEquals(1_000.0, mine.meters.toDouble(), 10.0)
        assertTrue(mine.mine && mine.street != null)
        assertEquals(300.0, mine.places.single().seconds.toDouble(), 2.0)
        assertTrue(decodePolyline(mine.line).size > 10)

        runAgo(b, 50, mps = 4.0)
        runAgo(c, 40, mps = 5.0)
        share(b)
        val both = play(b).segments.single()
        assertEquals(listOf("Ben", "Ana"), both.places.map { it.name }, "Cleo doesn't play")
        assertEquals(250.0, both.places.first().seconds.toDouble(), 2.0)
        assertTrue(!both.mine && both.places.first().you)
        assertTrue(play(c).segments.isEmpty())
        perform(delete(ApiPaths.streetSegment(both.id), b)).problem(404)

        assertTrue(perform(delete(ApiPaths.streetSegment(mine.id), a)).decode<TownPlayDto>().segments.isEmpty())
    }

    /** One point a second at [mps] along [way], from its start. */
    private fun track(mps: Double, meters: Int, way: (Double) -> Pair<Double, Double>): Track {
        val n = (meters / mps).toInt()
        val points = (0..n).map { way(it * mps) }
        return Track(DoubleArray(n + 1) { it.toDouble() }, DoubleArray(n + 1) { points[it].first }, DoubleArray(n + 1) { points[it].second })
    }

    private fun place(x: Double, y: Double) = 44.8 + y / PER_DEGREE to 10.28 + x / (PER_DEGREE * cos(44.8 * PI / 180))

    @Test
    fun `a stretch is run from its start to its end, the whole way, and the best try counts`() {
        val road = { m: Double -> place(m, 0.0) }
        val stretch = Stretch((0..20).map { road(500.0 + it * 50) }, 1_000.0)
        assertEquals(250.0, stretch.best(track(4.0, 3_000, road))!!, 1.0)
        assertEquals(250.0, stretch.best(track(4.0, 3_000) { m -> place(m, 8.0 * sin(m / 40)) })!!, 3.0, "GPS strays")
        assertNull(stretch.best(track(4.0, 3_000) { m -> place(3_000 - m, 0.0) }), "the other way round")
        assertNull(stretch.best(track(4.0, 1_300, road)), "stopped early")
        assertNull(stretch.best(track(4.0, 3_000) { m -> if (m < 800) place(m, 0.0) else if (m < 1_000) place(800.0, m - 800) else if (m < 1_400) place(m - 200, 200.0) else if (m < 1_600) place(1_200.0, 1_600 - m) else place(m - 400, 0.0) }), "a way round")
        assertNull(stretch.best(track(15.0, 3_000, road)), "by car")
        // There, back and there again, faster.
        val twice = { m: Double -> if (m < 1_700) place(m, 0.0) else if (m < 3_100) place(3_400 - m, 0.0) else place(m - 2_800, 0.0) }
        val n = 700
        val at = DoubleArray(n) { it.toDouble() }
        val meters = DoubleArray(n) { if (it < 300) it * 4.0 * 1.4 else 1_680 + (it - 300) * 8.0 }
        val best = stretch.best(Track(at, DoubleArray(n) { twice(meters[it]).first }, DoubleArray(n) { twice(meters[it]).second }))
        assertEquals(125.0, best!!, 2.0)
        // A round course ends where it begins.
        val round = { m: Double -> place(160 * cos(m / 160), 160 * sin(m / 160)) }
        val lap = 2 * PI * 160
        assertEquals(lap / 4, Stretch((0..40).map { round(lap * it / 40) }, lap).best(track(4.0, 2_600, round))!!, 2.0)
    }
}
