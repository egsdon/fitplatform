package io.fitplatform.shared.friends

import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.people_alone
import io.fitplatform.shared.resources.people_floor_from_top
import io.fitplatform.shared.resources.people_level
import io.fitplatform.shared.resources.people_new_week
import io.fitplatform.shared.resources.people_second
import io.fitplatform.shared.resources.people_third
import io.fitplatform.shared.resources.people_top
import io.fitplatform.shared.uiText

/** A floor of the house on People, from the top down. */
sealed interface Floor {
    /** [days] they ran this week, 1 for Monday; null when they don't share that. [slot] picks their colour; null for you. */
    data class Someone(val id: String, val name: String, val points: Int, val days: Set<Int>?, val slot: Int?) : Floor

    data object ToLet : Floor
}

/** You and your friends by this week's points; [more] live here than there are [floors]. */
data class PeopleHouse(val floors: List<Floor>, val more: Int)

/** As many floors as the picture has room for. */
private const val FLOORS = 5

/** The floors around yours, or [all] of them. While there is room, some are to let. */
fun peopleHouse(friends: FriendsDto, all: Boolean): PeopleHouse {
    val runners = friends.runners.sortedByDescending { it.weekPoints }
    // By who they are, not how they stand: nobody changes colour during the week.
    val slots = runners.filter { !it.you }.map { it.id }.sorted().withIndex().associate { (i, id) -> id to i }
    val from = (runners.indexOfFirst { it.you } - FLOORS / 2).coerceIn(0, maxOf(0, runners.size - FLOORS))
    val shown = if (all) runners else runners.drop(from).take(FLOORS)
    val empty = if (runners.size < 2) 2 else if (runners.size < FLOORS) 1 else 0
    return PeopleHouse(shown.map { Floor.Someone(it.id, it.name, it.weekPoints, it.days?.toSet(), slots[it.id]) } + List(empty) { Floor.ToLet }, runners.size - shown.size)
}

/** Place among friends by points; those with the same share one. */
internal fun placeOf(f: FriendDto, all: List<FriendDto>): Int = 1 + all.count { it.weekPoints > f.weekPoints }

/** Where you live in it. */
fun houseTitle(friends: FriendsDto): UiText {
    val all = friends.runners
    val you = all.firstOrNull { it.you }
    if (you == null || all.size < 2) return uiText(Res.string.people_alone)
    if (all.all { it.weekPoints == 0 }) return uiText(Res.string.people_new_week)
    return when (val place = placeOf(you, all)) {
        1 -> all.firstOrNull { !it.you && it.weekPoints == you.weekPoints }?.let { uiText(Res.string.people_level, it.name) } ?: uiText(Res.string.people_top)
        2 -> uiText(Res.string.people_second)
        3 -> uiText(Res.string.people_third)
        else -> uiText(Res.string.people_floor_from_top, place)
    }
}
