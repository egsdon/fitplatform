package io.streethold.data.di

import io.streethold.data.repository.CrashRepositoryImpl
import io.streethold.data.repository.FriendGamesRepositoryImpl
import io.streethold.data.repository.FriendsRepositoryImpl
import io.streethold.data.repository.GymRepositoryImpl
import io.streethold.data.repository.HealthRepositoryImpl
import io.streethold.data.repository.HealthSettingsImpl
import io.streethold.data.repository.HourSettingsImpl
import io.streethold.data.repository.LetterRepositoryImpl
import io.streethold.data.repository.NewsRepositoryImpl
import io.streethold.data.repository.PeopleRepositoryImpl
import io.streethold.data.repository.PhotoRepositoryImpl
import io.streethold.data.repository.PlusRepositoryImpl
import io.streethold.data.repository.RecordSettingsImpl
import io.streethold.data.repository.RecordingStoreImpl
import io.streethold.data.repository.SafetyRepositoryImpl
import io.streethold.data.repository.ShoeRepositoryImpl
import io.streethold.data.repository.SkySettingsImpl
import io.streethold.data.repository.StreetsRepositoryImpl
import io.streethold.data.repository.TownRankRepositoryImpl
import io.streethold.data.repository.WeatherRepositoryImpl
import io.streethold.domain.ActivityStoryRepository
import io.streethold.domain.CrashRepository
import io.streethold.domain.FriendGamesRepository
import io.streethold.domain.FriendsRepository
import io.streethold.domain.GymRepository
import io.streethold.domain.HealthRepository
import io.streethold.domain.HealthSettings
import io.streethold.domain.HourSettings
import io.streethold.domain.LetterRepository
import io.streethold.domain.NewsRepository
import io.streethold.domain.PeopleRepository
import io.streethold.domain.PhotoRepository
import io.streethold.domain.PlusRepository
import io.streethold.domain.RecordSettings
import io.streethold.domain.RecordingStore
import io.streethold.domain.SafetyRepository
import io.streethold.domain.ShoeRepository
import io.streethold.data.repository.ReminderSettingsImpl
import io.streethold.domain.ReminderSettings
import io.streethold.data.api.ApiConfig
import io.streethold.data.api.FitApi
import io.streethold.data.auth.SessionManager
import io.streethold.data.auth.TokenStore
import io.streethold.data.db.FitDatabase
import io.streethold.data.push.PushHandler
import io.streethold.data.push.PushRegistrar
import io.streethold.data.push.PushTokens
import io.streethold.data.repository.ActivityRepositoryImpl
import io.streethold.data.repository.AuthRepositoryImpl
import io.streethold.data.repository.AccountRepositoryImpl
import io.streethold.data.repository.IntegrationRepositoryImpl
import io.streethold.data.repository.IntervalsRepositoryImpl
import io.streethold.data.repository.OfflineCopiesImpl
import io.streethold.data.repository.ProgressRepositoryImpl
import io.streethold.data.repository.ProfileRepositoryImpl
import io.streethold.data.repository.SignOutCleanup
import io.streethold.data.repository.TrainingRepositoryImpl
import io.streethold.domain.ActivityRepository
import io.streethold.domain.AuthRepository
import io.streethold.domain.AccountRepository
import io.streethold.domain.IntegrationRepository
import io.streethold.domain.IntervalsRepository
import io.streethold.domain.OfflineCopies
import io.streethold.domain.ProgressRepository
import io.streethold.domain.LoginUseCase
import io.streethold.domain.ProfileRepository
import io.streethold.domain.RegisterUseCase
import io.streethold.domain.SaveProfileUseCase
import io.streethold.domain.SkySettings
import io.streethold.domain.StreetsRepository
import io.streethold.domain.TownRankRepository
import io.streethold.domain.TrainingRepository
import app.cash.sqldelight.db.SqlDriver
import io.streethold.domain.WeatherRepository
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.IO
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module

/** Provided per platform: secure token store, SQLite driver, plain settings, HTTP engine. */
expect fun platformDataModule(): Module

fun dataModule(config: ApiConfig): Module = module {
    single { config }
    single { SessionManager(get<TokenStore>(), get()) }
    single { FitApi(get<HttpClientEngine>(), get(), get()) }
    single { FitDatabase(get<SqlDriver>()) }
    // Created at start: see SignOutCleanup.
    single(createdAtStart = true) { SignOutCleanup(get(), get()) }
    single<AuthRepository> { AuthRepositoryImpl(get(), get(), get()) }
    single { PushTokens() }
    single { PushHandler(get(), get(), get(), get()) }
    // Created at start: registers this phone's push address whenever someone is signed in.
    single(createdAtStart = true) { PushRegistrar(get(), get(), get()).also { it.start(CoroutineScope(SupervisorJob() + Dispatchers.Default)) } }
    single<ProfileRepository> { ProfileRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single { ActivityRepositoryImpl(get(), get(), get(), Dispatchers.IO) } binds arrayOf(ActivityRepository::class, ActivityStoryRepository::class)
    single<TrainingRepository> { TrainingRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<ProgressRepository> { ProgressRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<LetterRepository> { LetterRepositoryImpl(get()) }
    single<OfflineCopies> { OfflineCopiesImpl(get(), get(), get(), get(), Dispatchers.IO) }
    single<AccountRepository> { AccountRepositoryImpl(get(), get(), Dispatchers.IO, forget = get<FitDatabase>().recordingQueries.let { q -> { user -> q.deletePointsOf(user); q.deleteOf(user) } }) }
    single<PhotoRepository> { PhotoRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<IntegrationRepository> { IntegrationRepositoryImpl(get()) }
    single<IntervalsRepository> { IntervalsRepositoryImpl(get()).also { get<SessionManager>().onSignOut(it::forget) } }
    single<ReminderSettings> { ReminderSettingsImpl(get()) }
    single<HourSettings> { HourSettingsImpl(get()) }
    single<SkySettings> { SkySettingsImpl(get()) }
    single<WeatherRepository> { WeatherRepositoryImpl(get()) }
    single<StreetsRepository> { StreetsRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<TownRankRepository> { TownRankRepositoryImpl(get()) }
    single<SafetyRepository> { SafetyRepositoryImpl(get()) }
    single<FriendsRepository> { FriendsRepositoryImpl(get()) }
    single<PeopleRepository> { PeopleRepositoryImpl(get()) }
    single<CrashRepository> { CrashRepositoryImpl(get()) }
    single<FriendGamesRepository> { FriendGamesRepositoryImpl(get()) }
    single<PlusRepository> { PlusRepositoryImpl(get()) }
    single<NewsRepository> { NewsRepositoryImpl(get()) }
    single<GymRepository> { GymRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<HealthRepository> { HealthRepositoryImpl(get()) }
    single<HealthSettings> { HealthSettingsImpl(get()) }
    single<RecordSettings> { RecordSettingsImpl(get()) }
    single<RecordingStore> { RecordingStoreImpl(get(), get()) }
    single<ShoeRepository> { ShoeRepositoryImpl(get(), get(), get(), get(), Dispatchers.IO) }
    factory { RegisterUseCase(get()) }
    factory { LoginUseCase(get()) }
    factory { SaveProfileUseCase(get()) }
}
