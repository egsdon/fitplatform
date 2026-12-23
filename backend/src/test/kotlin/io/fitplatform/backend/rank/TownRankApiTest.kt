package io.fitplatform.backend.rank

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRankRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.toJavaInstant


class TownRankApiTest : IntegrationTest() {
    @Test
    fun `only those who joined are ranked, and only they see the others`() {
        val a = register(displayName = "Ana").accessToken
        val b = register(displayName = "Ben").accessToken
        val c = register(displayName = "Cleo").accessToken
        val none = register(displayName = "Dan").accessToken
        val now = Clock.System.now()
        fun runAgo(token: String, days: Int, mps: Double = 10.0 / 3) =
            importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (now - days.days).toJavaInstant(), distanceM = 5200.0, speedMps = mps)))
        fun town(token: String) = perform(get(ApiPaths.RANK_TOWN, token)).decode<TownRankDto>()
        fun join(token: String, on: Boolean) = perform(put(ApiPaths.RANK_TOWN, TownRankRequest(on), token)).decode<TownRankDto>()
        runAgo(a, 9)
        runAgo(b, 9)
        runAgo(b, 12)
        runAgo(b, 60)
        runAgo(b, 10, mps = 9.0) // a drive
        runAgo(c, 5)

        assertEquals(TownRankDto("Belgrade"), town(a))
        assertEquals(TownRankDto(), town(none))
        assertEquals(listOf("Ana"), join(a, true).runners.map { it.name })
        val ben = join(b, true)
        // Cleo runs here too, but never joined.
        assertEquals(listOf("Ben" to true, "Ana" to false), ben.runners.map { it.name to it.you })
        assertEquals(listOf("Ben" to false, "Ana" to true), town(a).runners.map { it.name to it.you })
        assertEquals(TownRankDto("Belgrade"), town(c))
        val (first, second) = ben.runners.map { it.points }
        // 26 minutes a run, each worth 1.3; the drive and the one two months ago add nothing. A challenge may add its 15.
        assertTrue(first in 68..68 + 90 && second in 34..34 + 45, "$first, $second")

        assertEquals(TownRankDto("Belgrade"), join(b, false))
        assertEquals(listOf("Ana"), town(a).runners.map { it.name })
    }
}
