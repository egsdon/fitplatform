package io.streethold.data.di

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.streethold.data.auth.KeystoreTokenStore
import io.streethold.data.auth.TokenStore
import io.streethold.data.db.FitDatabase
import io.streethold.domain.ServerClock
import kotlin.time.Duration.Companion.milliseconds
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformDataModule(): Module = module {
    single<TokenStore> { KeystoreTokenStore(androidContext()) }
    single<SqlDriver> { AndroidSqliteDriver(FitDatabase.Schema, androidContext(), "streethold.db") }
    single<Settings> {
        SharedPreferencesSettings(androidContext().getSharedPreferences("streethold_prefs", Context.MODE_PRIVATE))
    }
    single<HttpClientEngine> { OkHttp.create() }
    // How wrong the phone's clock is, kept for when there is no connection. Only here: Android says when the clock is
    // set, which makes what is kept wrong.
    single(createdAtStart = true) { SavedClock(get()) }
}

private class SavedClock(settings: Settings) {
    init {
        ServerClock.restore(settings.getLong(CLOCK_AHEAD, 0).milliseconds)
        ServerClock.onChange = { settings.putLong(CLOCK_AHEAD, it.inWholeMilliseconds) }
    }

    private companion object {
        const val CLOCK_AHEAD = "clock_ahead_ms"
    }
}
