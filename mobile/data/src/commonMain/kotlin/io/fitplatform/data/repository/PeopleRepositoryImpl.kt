package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.CrashRepository
import io.fitplatform.domain.CrashSettings
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository

class PeopleRepositoryImpl(private val api: FitApi) : PeopleRepository {
    override suspend fun find(name: String): Outcome<PeopleDto> = apiCall { api.findPeople(name) }

    override suspend fun requests(): Outcome<PeopleDto> = apiCall { api.followRequests() }

    override suspend fun answer(id: String, yes: Boolean): Outcome<PeopleDto> = apiCall { api.answerFollower(id, yes) }

    override suspend fun person(id: String): Outcome<PersonDto> = apiCall { api.person(id) }

    override suspend fun follow(id: String): Outcome<PersonDto> = apiCall { api.follow(id, true) }

    override suspend fun unfollow(id: String): Outcome<PersonDto> = apiCall { api.follow(id, false) }

    override suspend fun removeFollower(id: String): Outcome<PersonDto> = apiCall { api.removeFollower(id) }

    override suspend fun followers(id: String): Outcome<PeopleDto> = apiCall { api.followers(id) }

    override suspend fun following(id: String): Outcome<PeopleDto> = apiCall { api.following(id) }

    override suspend fun privacy(): Outcome<PrivacyDto> = apiCall { api.privacy() }

    override suspend fun changePrivacy(privacy: PrivacyDto): Outcome<PrivacyDto> = apiCall { api.changePrivacy(privacy) }

    override suspend fun photo(id: String): Outcome<ByteArray> = apiCall { api.personPhoto(id) }
}

class CrashRepositoryImpl(private val api: FitApi) : CrashRepository {
    override suspend fun send(report: CrashReportRequest): Outcome<Unit> = apiCall { api.reportCrash(report) }
}

class CrashSettingsImpl(private val settings: Settings) : CrashSettings {
    override var send: Boolean
        get() = settings.getBoolean(SEND, true)
        set(value) = settings.putBoolean(SEND, value)

    private companion object {
        const val SEND = "crash_reports"
    }
}
