package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.shared.rank.friendRows
import io.fitplatform.shared.rank.townRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LeaderboardTest {
    private val friends = listOf(FriendDto("me", "Me", 500, 40, you = true), FriendDto("ana", "Ana", 900, 60, photo = "p1"), FriendDto("ben", "Ben", 100, 40))

    @Test
    fun `friends are placed by this week and have their pictures`() {
        val rows = friendRows(friends, locked = false)
        assertEquals(listOf(2, 1, 2), rows.map { it.place })
        assertEquals(listOf(null, "p1", null), rows.map { it.photo })
        assertNull(friendRows(friends, locked = true).first().rank)
    }

    @Test
    fun `in the town only friends have their pictures`() {
        val town = TownRankDto("Parma", joined = true, runners = listOf(TownRunnerDto("Stranger", 700, id = "x"), TownRunnerDto("Ana", 600, id = "ana"), TownRunnerDto("Me", 1, you = true, id = "me")))
        val rows = townRows(town, mine = 650, held = 650, friends = friends)
        assertEquals(listOf("Stranger" to null, "Me" to null, "Ana" to "p1"), rows.map { it.name to it.photo })
        assertEquals(listOf(700, 650, 600), rows.map { it.points })
    }
}
