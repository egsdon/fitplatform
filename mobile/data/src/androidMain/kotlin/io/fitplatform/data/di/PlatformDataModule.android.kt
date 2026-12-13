package io.fitplatform.data.di

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.fitplatform.data.auth.KeystoreTokenStore
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformDataModule(): Module = module {
    single<TokenStore> { KeystoreTokenStore(androidContext()) }
    single<SqlDriver> { AndroidSqliteDriver(FitDatabase.Schema, androidContext(), "fitplatform.db") }
    single<Settings> {
        SharedPreferencesSettings(androidContext().getSharedPreferences("fitplatform_prefs", Context.MODE_PRIVATE))
    }
    single<HttpClientEngine> { OkHttp.create() }
}
