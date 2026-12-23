package io.fitplatform.domain

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto

/** Friends and their points; from the server each time, never saved. */
interface FriendsRepository {
    suspend fun get(): Outcome<FriendsDto>

    /** A code for one friend. */
    suspend fun invite(): Outcome<InviteDto>

    /** Uses a friend's code. */
    suspend fun add(code: String): Outcome<FriendsDto>
    suspend fun remove(id: String): Outcome<FriendsDto>
}
