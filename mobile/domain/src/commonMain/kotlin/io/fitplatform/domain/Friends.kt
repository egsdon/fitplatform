package io.fitplatform.domain

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.InviteDto

/** Friends and their points; from the server each time, never saved. */
interface FriendsRepository {
    suspend fun get(): Outcome<FriendsDto>

    /** A code for one friend. */
    suspend fun invite(): Outcome<InviteDto>

    /** Uses a friend's code. */
    suspend fun add(code: String): Outcome<FriendsDto>
    suspend fun remove(id: String): Outcome<FriendsDto>

    /** The friend to beat, or none. */
    suspend fun rival(id: String?): Outcome<FriendsDto>

    /** Whether friends see your runs, and whether they can race them; null leaves the second as it is. */
    suspend fun shareRuns(on: Boolean, racing: Boolean? = null): Outcome<FriendsDto>
    suspend fun cheer(runId: String, on: Boolean): Outcome<FriendsDto>

    /** A few words under a run. */
    suspend fun say(runId: String, text: String): Outcome<FriendsDto>
    suspend fun unsay(commentId: String): Outcome<FriendsDto>

    /** A friend's run to race. */
    suspend fun ghost(runId: String): Outcome<GhostDto>
    suspend fun askBattle(crewId: String): Outcome<FriendsDto>
    suspend fun answerBattle(id: String, yes: Boolean): Outcome<FriendsDto>
    suspend fun startCrew(name: String): Outcome<FriendsDto>

    /** Joins a friend's crew, or leaves yours with null. */
    suspend fun crew(id: String?): Outcome<FriendsDto>
}
