package io.fitplatform.data.di

import io.fitplatform.data.repository.CrashRepositoryImpl
import io.fitplatform.data.repository.FriendGamesRepositoryImpl
import io.fitplatform.data.repository.FriendsRepositoryImpl
import io.fitplatform.data.repository.GymRepositoryImpl
import io.fitplatform.data.repository.HealthRepositoryImpl
import io.fitplatform.data.repository.HealthSettingsImpl
import io.fitplatform.data.repository.HourSettingsImpl
import io.fitplatform.data.repository.JourneyRepositoryImpl
import io.fitplatform.data.repository.NewsRepositoryImpl
import io.fitplatform.data.repository.PeopleRepositoryImpl
import io.fitplatform.data.repository.PhotoRepositoryImpl
import io.fitplatform.data.repository.PlusRepositoryImpl
import io.fitplatform.data.repository.RecordSettingsImpl
import io.fitplatform.data.repository.RecordingStoreImpl
import io.fitplatform.data.repository.SafetyRepositoryImpl
import io.fitplatform.data.repository.ShoeRepositoryImpl
import io.fitplatform.data.repository.FeaturesImpl
import io.fitplatform.data.repository.SkySettingsImpl
import io.fitplatform.data.repository.StreetsRepositoryImpl
import io.fitplatform.data.repository.TownPlayRepositoryImpl
import io.fitplatform.data.repository.TownRankRepositoryImpl
import io.fitplatform.data.repository.WeatherRepositoryImpl
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.CrashRepository
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.HealthRepository
import io.fitplatform.domain.HealthSettings
import io.fitplatform.domain.HourSettings
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.NewsRepository
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.domain.PhotoRepository
import io.fitplatform.domain.PlusRepository
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.domain.ShoeRepository
import io.fitplatform.data.repository.ReminderSettingsImpl
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.TokenStore
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.push.PushHandler
import io.fitplatform.data.push.PushRegistrar
import io.fitplatform.data.push.PushTokens
import io.fitplatform.data.repository.ActivityRepositoryImpl
import io.fitplatform.data.repository.AuthRepositoryImpl
import io.fitplatform.data.repository.AccountRepositoryImpl
import io.fitplatform.data.repository.IntegrationRepositoryImpl
import io.fitplatform.data.repository.IntervalsRepositoryImpl
import io.fitplatform.data.repository.OfflineCopiesImpl
import io.fitplatform.data.repository.ProgressRepositoryImpl
import io.fitplatform.data.repository.ProfileRepositoryImpl
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.data.repository.TrainingRepositoryImpl
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.AccountRepository
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.OfflineCopies
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.LoginUseCase
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.RegisterUseCase
import io.fitplatform.domain.SaveProfileUseCase
import io.fitplatform.domain.Features
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.TownPlayRepository
import io.fitplatform.domain.TownRankRepository
import io.fitplatform.domain.TrainingRepository
import app.cash.sqldelight.db.SqlDriver
import io.fitplatform.domain.WeatherRepository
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
    single { SessionManager(get<TokenStore>()) }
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
    single<JourneyRepository> { JourneyRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<OfflineCopies> { OfflineCopiesImpl(get(), get(), get(), get(), Dispatchers.IO) }
    single<AccountRepository> { AccountRepositoryImpl(get(), get(), Dispatchers.IO, forget = get<FitDatabase>().recordingQueries.let { q -> { user -> q.deletePointsOf(user); q.deleteOf(user) } }) }
    single<PhotoRepository> { PhotoRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<IntegrationRepository> { IntegrationRepositoryImpl(get()) }
    single<IntervalsRepository> { IntervalsRepositoryImpl(get()).also { get<SessionManager>().onSignOut(it::forget) } }
    single<ReminderSettings> { ReminderSettingsImpl(get()) }
    single<HourSettings> { HourSettingsImpl(get()) }
    single<SkySettings> { SkySettingsImpl(get()) }
    single<Features> { FeaturesImpl(get()) }
    single<WeatherRepository> { WeatherRepositoryImpl(get()) }
    single<StreetsRepository> { StreetsRepositoryImpl(get(), get(), get(), Dispatchers.IO) }
    single<TownRankRepository> { TownRankRepositoryImpl(get()) }
    single<SafetyRepository> { SafetyRepositoryImpl(get()) }
    single<FriendsRepository> { FriendsRepositoryImpl(get()) }
    single<PeopleRepository> { PeopleRepositoryImpl(get()) }
    single<CrashRepository> { CrashRepositoryImpl(get()) }
    single<FriendGamesRepository> { FriendGamesRepositoryImpl(get()) }
    single<TownPlayRepository> { TownPlayRepositoryImpl(get()) }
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
