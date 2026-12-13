package io.fitplatform.data.di

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.NSUserDefaultsSettings
import com.russhwolf.settings.Settings
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.auth.decodeStoredTokens
import io.fitplatform.data.auth.encode
import io.fitplatform.data.db.FitDatabase
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSUserDefaults

actual fun platformDataModule(): Module = module {
    single<TokenStore> { KeychainTokenStore() }
    single<SqlDriver> { NativeSqliteDriver(FitDatabase.Schema, "fitplatform.db") }
    single<Settings> { NSUserDefaultsSettings(NSUserDefaults.standardUserDefaults) }
    single<HttpClientEngine> { Darwin.create() }
}

/** Tokens in the iOS Keychain (encrypted by the OS, not included in unencrypted backups). */
@OptIn(ExperimentalSettingsImplementation::class)
private class KeychainTokenStore : TokenStore {
    private val keychain = KeychainSettings(service = "io.fitplatform.session")

    override fun load(): StoredTokens? = keychain.getStringOrNull(KEY)?.let(::decodeStoredTokens)

    override fun save(tokens: StoredTokens) = keychain.putString(KEY, tokens.encode())

    override fun clear() = keychain.remove(KEY)

    private companion object {
        const val KEY = "session"
    }
}
