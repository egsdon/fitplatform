package io.fitplatform.domain

import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PrivacyDto

/** Who follows whom, and who sees what; from the server each time, never saved. */
interface PeopleRepository {
    /** By the start of any word of their name. */
    suspend fun find(name: String): Outcome<PeopleDto>

    /** Those who ask to follow you. */
    suspend fun requests(): Outcome<PeopleDto>
    suspend fun answer(id: String, yes: Boolean): Outcome<PeopleDto>
    suspend fun person(id: String): Outcome<PersonDto>

    /** At once, or once they say yes. */
    suspend fun follow(id: String): Outcome<PersonDto>
    suspend fun unfollow(id: String): Outcome<PersonDto>
    suspend fun removeFollower(id: String): Outcome<PersonDto>
    suspend fun followers(id: String): Outcome<PeopleDto>
    suspend fun following(id: String): Outcome<PeopleDto>
    suspend fun privacy(): Outcome<PrivacyDto>
    suspend fun changePrivacy(privacy: PrivacyDto): Outcome<PrivacyDto>

    /** Their picture, a JPEG. */
    suspend fun photo(id: String): Outcome<ByteArray> = Outcome.Failure(AppError.NotFound)
}

interface CrashRepository {
    suspend fun send(report: CrashReportRequest): Outcome<Unit>
}

/** Kept on the phone. */
interface CrashSettings {
    /** Whether the server hears where the app stopped by itself. */
    var send: Boolean
}
