package io.fitplatform.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.api.PhotoAnswer
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PhotoRepository
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

class PhotoRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : PhotoRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<ByteArray?> = session.state.flatMapLatest { state ->
        if (state is SessionState.SignedIn) db.cachedPhotoQueries.selectByUser(state.userId).asFlow().mapToOneOrNull(io) else flowOf(null)
    }

    override suspend fun refresh(): Outcome<Unit> {
        val user = session.currentUserId ?: return Outcome.Success(Unit)
        val tag = withContext(io) { db.cachedPhotoQueries.tagByUser(user).executeAsOneOrNull() }
        return apiCall { api.photo(tag?.ifEmpty { null }) }.map { answer ->
            when (answer) {
                PhotoAnswer.Same -> Unit
                PhotoAnswer.None -> keep(user, null)
                is PhotoAnswer.New -> keep(user, answer.jpeg, answer.tag)
            }
        }
    }

    override suspend fun set(jpeg: ByteArray): Outcome<Unit> {
        val user = session.currentUserId
        // Without a tag until the next refresh asks for it.
        return apiCall { api.setPhoto(jpeg) }.map { if (user != null) keep(user, jpeg) }
    }

    override suspend fun remove(): Outcome<Unit> {
        val user = session.currentUserId
        return apiCall { api.removePhoto() }.map { if (user != null) keep(user, null) }
    }

    private suspend fun keep(user: String, jpeg: ByteArray?, tag: String = "") = withContext(io) {
        when {
            session.currentUserId != user -> Unit // signed out meanwhile
            jpeg == null -> db.cachedPhotoQueries.deleteByUser(user)
            else -> db.cachedPhotoQueries.upsert(user, tag, jpeg)
        }
        Unit
    }
}
