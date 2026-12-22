package io.fitplatform.backend.journey

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.journey.CitiesDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneysDto
import io.fitplatform.contracts.api.journey.NewJourneyRequest
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class JourneyApiTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private fun cities(token: String, q: String? = null) = perform(get(ApiPaths.CITIES, token).apply { q?.let { param("q", it) } }).decode<CitiesDto>().cities
    private fun start(token: String, city: String) = perform(post(ApiPaths.JOURNEYS, NewJourneyRequest(city), token))
    private fun all(token: String) = perform(get(ApiPaths.JOURNEYS, token)).decode<JourneysDto>().journeys
    private fun runNow(token: String) = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = Instant.now().minusSeconds(60))))

    @Test
    fun `cities are found in any spelling, and the capitals nearest to your runs come first`() {
        val token = register().accessToken
        assertEquals("Vlorë" to "Albania", cities(token, "vlor").first().let { it.name to it.country })
        assertEquals("Prishtinë" to "Kosovo", cities(token, " PRISTINA").first().let { it.name to it.country })
        assertTrue(cities(token, "a").size in 2..12)
        assertTrue(cities(token, "xqzz").isEmpty())
        assertTrue(cities(token).isEmpty(), "nothing to be near to yet")

        runNow(token)
        val near = cities(token).map { it.name }
        assertFalse("Belgrade" in near, "they run there")
        assertTrue("Sarajevo" in near.take(4), "$near")
    }

    @Test
    fun `a journey follows the road from where you run, past its towns, to the city`() {
        val token = register().accessToken
        val prishtina = cities(token, "Prishtin").first().id
        assertEquals(ErrorCodes.INVALID_STATE, start(token, prishtina).problem(409).code, "no run to start from")
        runNow(token)
        FakeRoads.asked.clear()
        val j = start(token, prishtina).also { assertEquals(201, it.response.status, it.response.contentAsString) }.decode<JourneyDto>()
        assertEquals("Belgrade" to "Prishtinë", j.from to j.to)
        assertTrue(j.meters in 280_000..300_000, "${j.meters}")
        assertEquals("Prishtinë" to j.meters, j.stops.last().let { it.name to it.meters })
        assertTrue(j.stops.size in 2..17, "${j.stops}")
        assertTrue((listOf(0) + j.stops.map { it.meters }).zipWithNext().all { (a, b) -> b - a >= 9_000 }, "${j.stops}")
        assertTrue(j.route.length > 4)
        assertTrue("/20.4651,44.8040;21.1669,42.6727?" in FakeRoads.asked.single(), "only the cities' centres: ${FakeRoads.asked}")
        assertEquals(listOf(j), all(token))

        // Changed before arriving: the new one takes its place.
        val sofia = start(token, cities(token, "Sofia").first().id).decode<JourneyDto>()
        assertEquals(listOf(sofia), all(token))
        // Arrived: the next one sets off from there, and the old one stays.
        jdbc.sql("update journey set distance_m = 5000 where id = :id").param("id", UUID.fromString(sofia.id)).update()
        val skopje = start(token, cities(token, "Skopje").first().id).decode<JourneyDto>()
        assertEquals("Sofia", skopje.from)
        assertTrue(skopje.startsAt > sofia.startsAt)
        assertEquals(listOf(skopje.id, sofia.id), all(token).map { it.id })
    }

    @Test
    fun `no road, no road service and other people's journeys`() {
        val token = register().accessToken
        runNow(token)
        assertEquals(ErrorCodes.INVALID_STATE, start(token, cities(token, "Reykjav").first().id).problem(409).code)
        assertEquals(ErrorCodes.INVALID_STATE, start(token, cities(token, "Belgrade").first().id).problem(409).code)
        start(token, "0").problem(400)
        val sofia = cities(token, "Sofia").first().id
        FakeRoads.down = true
        try {
            assertEquals(ErrorCodes.ROADS_UNAVAILABLE, start(token, sofia).problem(503).code)
        } finally {
            FakeRoads.down = false
        }
        val mine = start(token, sofia).decode<JourneyDto>()
        val other = register().accessToken
        assertTrue(all(other).isEmpty())
        perform(delete(ApiPaths.journey(mine.id), other)).problem(404)
        assertEquals(204, perform(delete(ApiPaths.journey(mine.id), token)).response.status)
        assertTrue(all(token).isEmpty())
        assertEquals(401, perform(get(ApiPaths.JOURNEYS)).response.status)
    }
}
