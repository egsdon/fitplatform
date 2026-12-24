package io.fitplatform.shared

import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.shared.friends.Floor
import io.fitplatform.shared.friends.houseTitle
import io.fitplatform.shared.friends.peopleHouse
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.people_alone
import io.fitplatform.shared.resources.people_floor_from_top
import io.fitplatform.shared.resources.people_level
import io.fitplatform.shared.resources.people_new_week
import io.fitplatform.shared.resources.people_second
import io.fitplatform.shared.resources.people_third
import io.fitplatform.shared.resources.people_top
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeopleHouseTest {
    private fun friends(you: Int, vararg others: Pair<String, Int>, days: List<Int>? = emptyList()) = FriendsDto(
        (others.map { (n, p) -> FriendDto(n, n, p, p, days = days) } + FriendDto("me", "Me", you, you, you = true, days = listOf(1, 3))).sortedByDescending { it.weekPoints },
    )

    private fun names(f: FriendsDto, all: Boolean = false) = peopleHouse(f, all).floors.map { if (it is Floor.Someone) it.name else "-" }

    @Test
    fun `the most points live on top and the empty floor is at the bottom`() {
        assertEquals(listOf("Cleo", "Ana", "Me", "Ben", "-"), names(friends(243, "Ana" to 281, "Ben" to 148, "Cleo" to 400)))
        assertEquals(listOf("Me", "-", "-"), names(friends(20)))
        assertEquals(listOf("A", "B", "Me", "C", "D"), names(friends(5, "A" to 9, "B" to 8, "C" to 4, "D" to 3)))
    }

    @Test
    fun `of many it shows the five around you until all are asked for`() {
        val eight = arrayOf("A" to 90, "B" to 80, "C" to 70, "D" to 60, "E" to 50, "F" to 40, "G" to 30)
        assertEquals(listOf("C", "D", "Me", "E", "F"), names(friends(55, *eight)))
        assertEquals(listOf("Me", "A", "B", "C", "D"), names(friends(95, *eight)))
        assertEquals(listOf("D", "E", "F", "G", "Me"), names(friends(1, *eight)))
        assertEquals(3, peopleHouse(friends(55, *eight), all = false).more)
        assertEquals(8, names(friends(55, *eight), all = true).size)
        assertEquals(0, peopleHouse(friends(55, *eight), all = true).more)
    }

    @Test
    fun `lit windows are the days they ran and curtains hide those who do not share`() {
        val shared = peopleHouse(friends(10, "Ana" to 20, days = listOf(2, 5)), all = false).floors.filterIsInstance<Floor.Someone>()
        assertEquals(listOf(setOf(2, 5), setOf(1, 3)), shared.map { it.days })
        assertNull((peopleHouse(friends(10, "Ana" to 20, days = null), all = false).floors.first() as Floor.Someone).days)
    }

    @Test
    fun `a friend keeps their colour when the points change`() {
        fun colours(f: FriendsDto) = peopleHouse(f, all = true).floors.filterIsInstance<Floor.Someone>().associate { it.name to it.slot }
        val before = colours(friends(10, "Ana" to 20, "Ben" to 5, "Cleo" to 1))
        assertEquals(before, colours(friends(10, "Ana" to 2, "Ben" to 50, "Cleo" to 70)))
        assertNull(before["Me"])
        assertEquals(setOf(0, 1, 2), before.filterKeys { it != "Me" }.values.toSet())
    }

    @Test
    fun `the title says where you live`() {
        assertEquals(uiText(Res.string.people_top), houseTitle(friends(243, "Ben" to 148)))
        assertEquals(uiText(Res.string.people_second), houseTitle(friends(243, "Ana" to 281)))
        assertEquals(uiText(Res.string.people_third), houseTitle(friends(1, "Ana" to 281, "Ben" to 148)))
        assertEquals(uiText(Res.string.people_floor_from_top, 4), houseTitle(friends(1, "Ana" to 281, "Ben" to 148, "Cleo" to 2)))
        assertEquals(uiText(Res.string.people_level, "Ben"), houseTitle(friends(148, "Ben" to 148)))
        assertEquals(uiText(Res.string.people_new_week), houseTitle(friends(0, "Ben" to 0)))
        assertEquals(uiText(Res.string.people_alone), houseTitle(friends(20)))
    }
}
