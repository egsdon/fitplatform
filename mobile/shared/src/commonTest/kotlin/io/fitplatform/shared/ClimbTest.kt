package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.shared.home.Climb
import io.fitplatform.shared.home.ClimbGoal
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.rank.RankNow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ClimbTest {
    private fun friends(you: Int, vararg others: Pair<String, Int>, live: String? = null) = FriendsDto(
        runners = (others.map { (n, p) -> FriendDto(n, n, p, p) } + FriendDto("me", "Me", you, you, you = true)).sortedByDescending { it.weekPoints },
        live = listOfNotNull(live?.let { LiveRunDto(it, it, 1000.0, 300, Instant.fromEpochSeconds(0), 5) }),
    )

    private fun climb(f: FriendsDto) = Climb.of(f)!!

    @Test
    fun `it goes to the friend just ahead`() {
        assertEquals(ClimbGoal.Catch("Ana", 38), climb(friends(243, "Ana" to 281, "Ben" to 148, "Cleo" to 400)).goal)
        assertEquals(ClimbGoal.Lead(95), climb(friends(243, "Ben" to 148)).goal)
        assertEquals(ClimbGoal.Level("Ben"), climb(friends(148, "Ben" to 148)).goal)
        assertEquals(ClimbGoal.Catch("Ana", 1), climb(friends(148, "Ben" to 148, "Ana" to 149)).goal)
        assertEquals(ClimbGoal.NewWeek, climb(friends(0, "Ben" to 0)).goal)
    }

    @Test
    fun `everyone stands in order and apart and on the hill`() {
        for (f in listOf(friends(243, "Ana" to 244, "Ben" to 242, "Cleo" to 243, "Dani" to 245, "Eli" to 1, "Finn" to 2), friends(0, "Ana" to 0, "Ben" to 0, "Cleo" to 300), friends(9, "Ana" to 0))) {
            val row = climb(f).climbers
            assertTrue(row.size <= 6)
            row.zipWithNext { a, b -> assertTrue(b.at - a.at > 0.07f, "$row") }
            assertTrue(row.first().at >= 0.1f && row.last().at < 0.8f, "$row")
            assertEquals(1, row.count { it.you })
            assertTrue(row.first { it.you }.named)
            row.filter { it.named }.zipWithNext { a, b -> assertTrue(b.at - a.at >= 0.159f, "$row") }
        }
    }

    @Test
    fun `whoever is out running is always there`() {
        val row = climb(friends(500, "Ana" to 510, "Ben" to 490, "Cleo" to 480, "Dani" to 470, "Eli" to 520, "Finn" to 3, live = "Finn")).climbers
        assertTrue(row.single { it.id == "Finn" }.live)
    }

    @Test
    fun `without friends it goes to the next rank`() {
        assertNull(Climb.of(friends(20)))
        fun rank(points: Int) = Climb.of(RankNow(points, RankMath.at(points), RankMath.LADDER.firstOrNull { it.from > points }, null, emptyList()))!!
        assertEquals(20, (rank(400).goal as ClimbGoal.ToRank).points)
        assertTrue(rank(400).you > rank(350).you)
        assertEquals(1, (rank(0).goal as ClimbGoal.ToRank).points)
        assertTrue(rank(5000).goal is ClimbGoal.Top)
    }
}
