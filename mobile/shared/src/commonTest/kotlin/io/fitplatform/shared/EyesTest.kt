package io.fitplatform.shared

import io.fitplatform.shared.eyes.EyesCamera
import io.fitplatform.shared.eyes.EyesPlayer
import io.fitplatform.shared.eyes.EyesRun
import io.fitplatform.shared.eyes.EyesTown
import io.fitplatform.shared.eyes.EyesWay
import io.fitplatform.shared.film.Film
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** The town through a runner's eyes: where they are, where they look, and where a friend stands in the picture. */
class EyesTest {
    private val lat = 41.0
    private val perLng = 111_320 * cos(lat * PI / 180)
    private fun place(east: Double, north: Double) = lat + north / 111_320 to 20.0 + east / perLng
    private fun EyesWay.eastOf(m: Double) = (at(m).second - 20.0) * perLng
    private fun EyesWay.northOf(m: Double) = (at(m).first - lat) * 111_320
    private fun EyesWay.degrees(m: Double) = towards(m).let { atan2(it.east, it.north) * 180 / PI }

    private val north = List(101) { place(0.0, it * 10.0) }

    @Test
    fun goesAlongTheWay() {
        val way = assertNotNull(EyesWay.of(north))
        assertEquals(1000.0, way.meters, 3.0)
        assertEquals(500.0, way.northOf(500.0), 3.0)
        assertEquals(0.0, way.degrees(500.0), 0.5)
        assertEquals(0.0, way.degrees(way.meters), 0.5, "at its end one still looks ahead")
    }

    /** A watch is a few metres off, now to the left, now to the right: the eyes don't shake with it. */
    @Test
    fun aShakyRecordingIsSteady() {
        val way = assertNotNull(EyesWay.of(List(201) { place(if (it % 2 == 0) 3.0 else -3.0, it * 5.0) }))
        for (m in 40..900 step 7) {
            assertTrue(abs(way.degrees(m.toDouble())) < 8, "looks ${way.degrees(m.toDouble())} at $m")
            assertTrue(abs(way.eastOf(m.toDouble())) < 1.5, "is ${way.eastOf(m.toDouble())} off at $m")
        }
    }

    @Test
    fun turnsACornerWithoutAJump() {
        val way = assertNotNull(EyesWay.of(List(31) { place(0.0, it * 10.0) } + List(30) { place((it + 1) * 10.0, 300.0) }))
        assertEquals(0.0, way.degrees(200.0), 1.0)
        assertEquals(90.0, way.degrees(400.0), 1.0)
        var last = way.degrees(200.0)
        for (m in 201..400) way.degrees(m.toDouble()).let { assertTrue(abs(it - last) < 9, "${it - last} at $m"); last = it }
    }

    @Test
    fun standingStillOrTooShortIsNothingToRunThrough() {
        assertNull(EyesWay.of(List(50) { place(0.0, 0.0) }))
        assertNull(EyesWay.of(listOf(place(0.0, 0.0), place(0.0, 20.0))))
        assertNull(EyesWay.of(emptyList()))
        assertNotNull(EyesWay.of(north.flatMap { listOf(it, it, it) }), "a stop on the way is no trouble")
    }

    @Test
    fun aFriendAheadStandsUnderTheHorizonAndGetsSmallerFurtherAway() {
        val camera = EyesCamera(lat, tall = 850.0)
        val near = assertNotNull(camera.spot(ahead = 10.0, right = 0.0, width = 700f, height = 1600f))
        val far = assertNotNull(camera.spot(ahead = 30.0, right = 0.0, width = 700f, height = 1600f))
        assertEquals(350f, near.feet.x, 0.5f)
        assertTrue(near.feet.y > far.feet.y && near.metre > far.metre * 2.5f)
        assertTrue(assertNotNull(camera.spot(10.0, 1.0, 700f, 1600f)).feet.x > 350f)
        assertNull(camera.spot(1.0, 0.0, 700f, 1600f), "too close to be seen whole")
        assertNull(camera.spot(-5.0, 0.0, 700f, 1600f), "behind")
        assertNull(camera.spot(400.0, 0.0, 700f, 1600f), "too far to be seen")
    }

    /** The eyes are as high as a runner's, whatever the phone. */
    @Test
    fun looksFromEyeHeight() {
        for (tall in listOf(600.0, 850.0, 1300.0)) {
            val c = EyesCamera(lat, tall)
            assertEquals(1.7, 1.5 * tall * c.metre * cos(c.pitch * PI / 180), 0.01)
            assertTrue(c.pitch in 80.0..89.0)
        }
    }

    /** [north] in so many seconds for each 10 m. */
    private fun film(each: Int) = assertNotNull(Film.of(north, List(north.size) { it * each }))

    @Test
    fun runsAsItWasRunAndTheFriendTheirOwnWay() {
        val run = assertNotNull(EyesRun.of(film(3), film(4)))
        assertEquals(300.0, run.seconds)
        assertEquals(500.0, run.at(150.0), 3.0)
        assertEquals(375.0, assertNotNull(run.friendAt(150.0)), 3.0)
        assertEquals(run.way.meters, assertNotNull(EyesRun.of(film(3), film(2))?.friendAt(280.0)), 0.1, "they wait at the end")
        assertNull(assertNotNull(EyesRun.of(film(3), null)).friendAt(150.0))
    }

    @Test
    fun playsTwiceAsFastUntilTheEndAndThenAgain() {
        val player = EyesPlayer(assertNotNull(EyesRun.of(film(3), null)), playing = true)
        repeat(100) { player.forward(0.05) }
        assertEquals(10.0, player.seconds, 0.001)
        player.forward(60.0)
        assertTrue(player.seconds < 11, "coming back to the app doesn't jump ahead")
        player.seek(0.999f)
        repeat(100) { player.forward(0.05) }
        assertEquals(300.0, player.seconds)
        assertFalse(player.playing)
        player.toggle()
        assertTrue(player.playing)
        assertEquals(0.0, player.seconds)
    }

    /** The server's lines are to a metre: seen from the street, their kerbs would zigzag. */
    @Test
    fun aStreetRoundedToAMetreIsStraightAgain() {
        fun rounded(at: Pair<Double, Double>) = (at.first * 1e5).roundToInt() / 1e5 to (at.second * 1e5).roundToInt() / 1e5
        val street = List(30) { rounded(place(it * 7.0, it * 3.0)) } + List(10) { rounded(place(204.0 + it, 87.0 - (it + 1) * 9.0)) }
        val steady = EyesTown.steady(street)
        assertEquals(3, steady.size, "two straight parts and the corner between them")
        assertEquals(listOf(street[0], street[29], street[39]), steady)
        assertEquals(2, EyesTown.steady(street.take(2)).size)
    }

    /** What the map is given has to be readable for it: whole shapes, a lamp every so often, on both sides of the way. */
    @Test
    fun theTownStandsAlongTheWay() {
        val way = assertNotNull(EyesWay.of(north))
        fun features(json: String) = Json.parseToJsonElement(json).jsonObject.getValue("features").jsonArray
        assertEquals(39, features(EyesTown.posts(way)).size)
        assertEquals(39, features(EyesTown.lights(way)).size)
        assertEquals(39, features(EyesTown.pools(way)).size)
        assertTrue(features(EyesTown.sky(way, 500.0)).size > 1000)
        Json.parseToJsonElement(EyesTown.style(0.028))
    }
}
