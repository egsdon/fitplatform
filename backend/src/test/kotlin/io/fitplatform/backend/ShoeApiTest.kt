package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.ShoesDto
import com.garmin.fit.Sport
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShoeApiTest : IntegrationTest() {
    private fun shoes(token: String) = perform(get(ApiPaths.ME_SHOES, token)).decode<ShoesDto>().shoes
    private fun add(token: String, name: String, startKm: Double = 0.0) =
        perform(post(ApiPaths.ME_SHOES, NewShoeRequest(name, startKm * 1000), token))
    private fun change(token: String, id: String, req: ShoeChangeRequest) = perform(patch(ApiPaths.ME_SHOE.replace("{id}", id), req, token))
    private fun detail(token: String, id: String) = perform(get(ApiPaths.ACTIVITY.replace("{id}", id), token)).decode<ActivityDetailDto>()
    private fun runNow(token: String, minutesAgo: Long = 0, sport: Sport = Sport.RUNNING) =
        importFit(token, FitFixtures.activity(FitFixtures.Spec(start = Instant.now().minusSeconds(minutesAgo * 60), sport = sport)))

    @Test
    fun `new runs get the default shoe from the day it was added, and each shoe adds up its runs`() {
        val token = register().accessToken
        val old = runNow(token, minutesAgo = 3 * 24 * 60)
        val first = add(token, "Pegasus 41", startKm = 120.0).also { assertEquals(201, it.response.status) }.decode<ShoeDto>()
        assertTrue(first.isDefault, "the first shoe is the default")
        assertEquals(120_000.0, first.distanceM)

        val run = runNow(token)
        val ride = runNow(token, sport = Sport.CYCLING)
        assertEquals(ActivityShoeDto(first.id, "Pegasus 41"), detail(token, run).shoe)
        assertNull(detail(token, old).shoe, "a run from before the shoe was added keeps none")
        assertNull(detail(token, ride).shoe, "only runs")
        assertEquals(listOf(125_200.0 to 1), shoes(token).map { it.distanceM to it.runs })

        // A second shoe, made the default; the first stays as it is.
        val second = add(token, "  Trail shoe  ").decode<ShoeDto>()
        assertEquals("Trail shoe", second.name)
        assertFalse(second.isDefault)
        assertTrue(change(token, second.id, ShoeChangeRequest(isDefault = true)).decode<ShoeDto>().isDefault)
        assertEquals(listOf("Trail shoe" to true, "Pegasus 41" to false), shoes(token).map { it.name to it.isDefault })

        // An old run put on a shoe by hand, then moved to none.
        val put = perform(put(ApiPaths.ACTIVITY_SHOE.replace("{id}", old), ActivityShoeDto(first.id), token)).decode<ActivityShoeDto>()
        assertEquals(first.id, put.shoeId)
        assertEquals(2, shoes(token).single { it.id == first.id }.runs)
        assertEquals(ActivityShoeDto(), perform(put(ApiPaths.ACTIVITY_SHOE.replace("{id}", old), ActivityShoeDto(), token)).decode<ActivityShoeDto>())

        // Retired: no longer the default, listed last; deleted: its runs lose it.
        val retired = change(token, second.id, ShoeChangeRequest(retired = true)).decode<ShoeDto>()
        assertTrue(retired.retired && !retired.isDefault)
        assertEquals(listOf("Pegasus 41", "Trail shoe"), shoes(token).map { it.name })
        assertNull(detail(token, runNow(token, minutesAgo = -120)).shoe, "no default left")
        assertEquals(204, perform(delete(ApiPaths.ME_SHOE.replace("{id}", first.id), token)).response.status)
        assertNull(detail(token, run).shoe)
        assertEquals(listOf("Trail shoe"), shoes(token).map { it.name })
    }

    @Test
    fun `names, distances and other people's shoes and runs are checked`() {
        val token = register().accessToken
        assertEquals(400, add(token, " ").response.status)
        assertEquals(400, add(token, "x".repeat(61)).response.status)
        assertEquals(400, add(token, "Shoe", startKm = -1.0).response.status)
        val shoe = add(token, "Shoe").decode<ShoeDto>()
        assertEquals(400, change(token, shoe.id, ShoeChangeRequest(isDefault = false)).response.status)
        assertEquals(400, change(token, shoe.id, ShoeChangeRequest(retired = true, isDefault = true)).response.status)
        assertEquals(201.5, change(token, shoe.id, ShoeChangeRequest(name = "Shoe", startDistanceM = 201.5)).decode<ShoeDto>().distanceM)

        val other = register().accessToken
        val theirRun = runNow(other)
        assertTrue(shoes(other).isEmpty())
        assertEquals(404, change(other, shoe.id, ShoeChangeRequest(name = "Mine")).response.status)
        assertEquals(404, perform(delete(ApiPaths.ME_SHOE.replace("{id}", shoe.id), other)).response.status)
        assertEquals(404, perform(put(ApiPaths.ACTIVITY_SHOE.replace("{id}", theirRun), ActivityShoeDto(shoe.id), token)).response.status)
        assertEquals(404, perform(put(ApiPaths.ACTIVITY_SHOE.replace("{id}", theirRun), ActivityShoeDto(shoe.id), other)).response.status)
        assertEquals(401, perform(get(ApiPaths.ME_SHOES)).response.status)
    }
}
