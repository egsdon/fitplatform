package io.fitplatform.backend.rank

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.asked
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRankRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class TownRankApiTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    /** Others' tests run in the same town. */
    @BeforeEach
    fun nobodyJoined() {
        jdbc.sql("update user_profile set share_rank = false where share_rank").update()
    }

    @Test
    fun `only those who joined are ranked, and only they see the others`() {
        val a = register(displayName = "Ana").accessToken
        val b = register(displayName = "Ben").accessToken
        val c = register(displayName = "Cleo").accessToken
        val none = register(displayName = "Dan").accessToken
        fun runAgo(token: String, days: Int, mps: Double = 10.0 / 3) =
            importFit(token, FitFixtures.activity(FitFixtures.Spec(start = ago(days, token), distanceM = 5200.0, speedMps = mps)))
        fun town(token: String) = perform(get(ApiPaths.RANK_TOWN, token)).decode<TownRankDto>()
        fun join(token: String, on: Boolean) = perform(put(ApiPaths.RANK_TOWN, TownRankRequest(on), token)).decode<TownRankDto>()
        runAgo(a, 9)
        runAgo(b, 9)
        runAgo(b, 12)
        runAgo(b, 60)
        runAgo(b, 10, mps = 9.0) // a drive
        runAgo(c, 5)

        assertEquals(TownRankDto("Parma"), town(a))
        assertEquals(TownRankDto(), town(none))
        assertEquals(listOf("Ana"), join(a, true).runners.map { it.name })
        val ben = join(b, true)
        // Cleo runs here too, but never joined.
        assertEquals(listOf("Ben" to true, "Ana" to false), ben.runners.map { it.name to it.you })
        assertEquals(listOf("Ben" to false, "Ana" to true), town(a).runners.map { it.name to it.you })
        assertEquals(TownRankDto("Parma"), town(c))
        val (first, second) = ben.runners.map { it.points }
        // 26 minutes a run, each worth 1.3; the drive and the one two months ago add nothing. A challenge may add its 15.
        assertTrue(first in 68..68 + 90 && second in 34..34 + 45, "$first, $second")

        assertEquals(TownRankDto("Parma"), join(b, false))
        assertEquals(listOf("Ana"), town(a).runners.map { it.name })
    }

    @Test
    fun `a rank stays until a week without running, the same on every page`() {
        fun runner(name: String, vararg days: Int) = register(displayName = name).also { r ->
            days.forEach { importFit(r.accessToken, FitFixtures.activity(FitFixtures.Spec(start = ago(it, r.accessToken), distanceM = 5200.0))) }
            perform(put(ApiPaths.RANK_TOWN, TownRankRequest(true), r.accessToken))
        }
        // Two runs that don't count any more. Both had them three weeks ago, but only one ran this week.
        val a = runner("Ana", 2, 30, 40)
        runner("Ben", 9, 30, 40)
        val (ana, ben) = perform(get(ApiPaths.RANK_TOWN, a.accessToken)).decode<TownRankDto>().runners.sortedBy { it.name }
        assertTrue(ana.held > ana.points && ana.points > 0, "$ana")
        assertEquals(ben.points, ben.held)
        assertEquals(ana.held, perform(get(ApiPaths.FRIENDS, a.accessToken)).decode<FriendsDto>().runners.single().held)
        assertEquals(ana.held, perform(get(ApiPaths.person(a.userId), a.accessToken)).decode<PersonDto>().held)
    }

    @Test
    fun `more runners don't mean more questions to the database`() {
        val me = register(displayName = "Me")
        fun joins(name: String) = register(displayName = name).also {
            importFit(it.accessToken, FitFixtures.activity(FitFixtures.Spec(start = ago(3, it.accessToken))))
            perform(put(ApiPaths.RANK_TOWN, TownRankRequest(true), it.accessToken))
            val code = perform(postAction(ApiPaths.FRIENDS_INVITES, me.accessToken)).decode<InviteDto>().code
            perform(post(ApiPaths.FRIENDS, AddFriendRequest(code), it.accessToken))
        }
        importFit(me.accessToken, FitFixtures.activity(FitFixtures.Spec(start = ago(2, me.accessToken))))
        perform(put(ApiPaths.RANK_TOWN, TownRankRequest(true), me.accessToken))
        joins("One")
        fun questions(path: String): Int {
            perform(get(path, me.accessToken)) // what is worked out once
            return asked { assertEquals(200, perform(get(path, me.accessToken)).response.status) }.size
        }
        val before = listOf(ApiPaths.RANK_TOWN, ApiPaths.FRIENDS).associateWith(::questions)
        assertTrue(before.values.all { it > 0 }, "$before")
        repeat(4) { joins("More $it") }
        assertEquals(before, before.keys.associateWith(::questions))
        assertEquals(6, perform(get(ApiPaths.RANK_TOWN, me.accessToken)).decode<TownRankDto>().runners.size)
    }
}
