package io.streethold.data.di

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.NSUserDefaultsSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import io.streethold.data.auth.StoredTokens
import io.streethold.data.auth.TokenStore
import io.streethold.data.auth.decodeStoredTokens
import io.streethold.data.auth.encode
import io.streethold.data.db.FitDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSUserDefaults

actual fun platformDataModule(): Module = module {
    single<TokenStore> { KeychainTokenStore() }
    single<SqlDriver> { NativeSqliteDriver(FitDatabase.Schema, "streethold.db") }
    single<Settings> { NSUserDefaultsSettings(NSUserDefaults.standardUserDefaults) }
    single<HttpClientEngine> { Darwin.create() }
}

/** Tokens in the iOS Keychain (encrypted by the OS, not included in unencrypted backups). */
@OptIn(ExperimentalSettingsImplementation::class)
private class KeychainTokenStore : TokenStore {
    private val keychain = KeychainSettings(service = "io.streethold.session")

    override fun load(): StoredTokens? = keychain.getStringOrNull(KEY)?.let(::decodeStoredTokens)

    override fun save(tokens: StoredTokens) = keychain.putString(KEY, tokens.encode())

    override fun clear() = keychain.remove(KEY)

    private companion object {
        const val KEY = "session"
    }
}
