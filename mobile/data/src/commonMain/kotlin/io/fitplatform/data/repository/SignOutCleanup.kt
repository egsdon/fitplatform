package io.fitplatform.data.repository

import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase

/**
 * Personal data must not outlive the session on a shared device: signing out empties every saved table. Created when
 * the app starts, so this holds even for data whose screen was not opened since then.
 */
class SignOutCleanup(session: SessionManager, private val db: FitDatabase) {
    init {
        session.onSignOut(::clear)
    }

    fun clear() {
        db.transaction {
            db.cachedProfileQueries.deleteAll()
            db.cachedPhotoQueries.deleteAll()
            db.cachedActivityQueries.deleteAll()
            db.cachedActivityDetailQueries.deleteAll()
            db.cachedActivityPhotoQueries.deleteAll()
            db.syncCursorQueries.deleteAll()
            db.cachedProgressQueries.deleteAll()
            db.cachedJourneysQueries.deleteAll()
            db.cachedCalendarQueries.deleteAllWeeks()
            db.cachedCalendarQueries.deleteAllStates()
            db.cachedCalendarQueries.deleteAllComparisons()
        }
    }
}
