package io.fitplatform.shared.di

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.di.dataModule
import io.fitplatform.data.di.platformDataModule
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ResetPasswordUseCase
import io.fitplatform.domain.SessionState
import io.fitplatform.shared.AppViewModel
import io.fitplatform.shared.CrashReports
import io.fitplatform.shared.Hours
import io.fitplatform.shared.ServerLinks
import io.fitplatform.shared.activities.ActivitiesViewModel
import io.fitplatform.shared.activities.ActivityDetailViewModel
import io.fitplatform.shared.activities.AddActivityViewModel
import io.fitplatform.shared.activities.AfterRunViewModel
import io.fitplatform.shared.activities.ArrivedViewModel
import io.fitplatform.shared.activities.ImportViewModel
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.activities.RunPhotos
import io.fitplatform.shared.auth.ForgotViewModel
import io.fitplatform.shared.auth.LoginViewModel
import io.fitplatform.shared.auth.RegisterViewModel
import io.fitplatform.shared.auth.WelcomeBook
import io.fitplatform.shared.auth.WelcomeViewModel
import io.fitplatform.shared.calendar.AdviceViewModel
import io.fitplatform.shared.calendar.CalendarViewModel
import io.fitplatform.shared.calendar.GarminSendingViewModel
import io.fitplatform.shared.calendar.KnownPaces
import io.fitplatform.shared.calendar.PlanDraftViewModel
import io.fitplatform.shared.calendar.PlanViewModel
import io.fitplatform.shared.calendar.PlansViewModel
import io.fitplatform.shared.calendar.RaceViewModel
import io.fitplatform.shared.calendar.WorkoutEditorViewModel
import io.fitplatform.shared.calendar.WorkoutStart
import io.fitplatform.shared.calendar.WorkoutViewModel
import io.fitplatform.shared.friends.FindPeopleViewModel
import io.fitplatform.shared.friends.FriendsViewModel
import io.fitplatform.shared.friends.PeopleListViewModel
import io.fitplatform.shared.friends.PeoplePhotos
import io.fitplatform.shared.friends.PersonViewModel
import io.fitplatform.shared.friends.PrivacyViewModel
import io.fitplatform.shared.gym.GymDrafts
import io.fitplatform.shared.gym.GymEditViewModel
import io.fitplatform.shared.gym.GymViewModel
import io.fitplatform.shared.health.HealthBook
import io.fitplatform.shared.health.HealthViewModel
import io.fitplatform.shared.home.HomeNews
import io.fitplatform.shared.home.HomeViewModel
import io.fitplatform.shared.home.YearSeen
import io.fitplatform.shared.journey.JourneyViewModel
import io.fitplatform.shared.legal.AgreeViewModel
import io.fitplatform.shared.legal.TermsBook
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusViewModel
import io.fitplatform.shared.profile.AppVersion
import io.fitplatform.shared.profile.GarminViewModel
import io.fitplatform.shared.profile.IntervalsViewModel
import io.fitplatform.shared.profile.MyAccountViewModel
import io.fitplatform.shared.profile.PhotoViewModel
import io.fitplatform.shared.profile.ProfileViewModel
import io.fitplatform.shared.progress.ProgressViewModel
import io.fitplatform.shared.progress.YearViewModel
import io.fitplatform.shared.progress.YouViewModel
import io.fitplatform.shared.rank.RankBook
import io.fitplatform.shared.rank.RankViewModel
import io.fitplatform.shared.rank.SeasonBook
import io.fitplatform.shared.rank.SeasonViewModel
import io.fitplatform.shared.rank.TownRankViewModel
import io.fitplatform.shared.rank.WeekBook
import io.fitplatform.shared.rank.WeekViewModel
import io.fitplatform.shared.rank.WonAwardsViewModel
import io.fitplatform.shared.record.RecordViewModel
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.reminders.BackgroundCheck
import io.fitplatform.shared.reminders.FollowNews
import io.fitplatform.shared.reminders.MorningReminders
import io.fitplatform.shared.reminders.ReminderViewModel
import io.fitplatform.shared.reminders.RivalNews
import io.fitplatform.shared.reminders.RunArrivals
import io.fitplatform.shared.reminders.RunNews
import io.fitplatform.shared.reminders.StreetNews
import io.fitplatform.shared.safety.SafetyLinkViewModel
import io.fitplatform.shared.safety.SafetyViewModel
import io.fitplatform.shared.shoes.ShoesViewModel
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.streets.StreetRouteViewModel
import io.fitplatform.shared.streets.StreetsViewModel
import io.fitplatform.shared.streets.TerritoryViewModel
import io.fitplatform.shared.streets.TownPlayViewModel
import io.fitplatform.shared.town.StreetViewModel
import io.fitplatform.shared.town.TownViewModel
import io.fitplatform.shared.trophies.TrophiesViewModel
import io.fitplatform.shared.trophies.TrophyBook
import io.fitplatform.shared.widget.HomeWidgets
import io.fitplatform.shared.widget.TodayWidget
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

val sharedModule = module {
    viewModelOf(::AppViewModel)
    viewModel { HomeViewModel(get(), get(), get(), get(), offlineCopies = get(), progress = get(), reminders = get(), widgets = getOrNull(), news = get(), trophies = get(), yearSeen = get(), seasons = get(), weeks = get(), recorder = get(), ranks = get()) }
    single { RunRecorder(get(), get(), get(), get(), voice = getOrNull(), strap = getOrNull(), settings = get(), games = get(), safety = get()) }
    viewModel { RecordViewModel(get(), get(), get(), get(), getOrNull(), get()) }
    single { YearSeen(get()) }
    viewModelOf(::LoginViewModel)
    viewModel { RegisterViewModel(get(), get()) }
    viewModel { (email: String) -> ForgotViewModel(ResetPasswordUseCase(get()), email) }
    single { WelcomeBook(get()) }
    single { TermsBook(get(), get()) }
    viewModelOf(::AgreeViewModel)
    viewModelOf(::SafetyViewModel)
    viewModelOf(::WelcomeViewModel)
    viewModel { FriendsViewModel(get(), get(), get(), get(), get(), ranks = get()) }
    single { PlusBook(get(), getOrNull(), get(), onTrial = { get<MorningReminders>().refreshQuietly() }) }
    single { HomeNews(get(), get()) }
    viewModel { PlusViewModel(get(), getOrNull()) }
    viewModel { TownPlayViewModel(get(), get()) }
    viewModelOf(::ProfileViewModel)
    viewModelOf(::MyAccountViewModel)
    viewModel { PhotoViewModel(get()) }
    viewModelOf(::GarminViewModel)
    viewModelOf(::IntervalsViewModel)
    viewModelOf(::GarminSendingViewModel)
    viewModel { ProgressViewModel(get(), get(), get(), ranks = get()) }
    viewModel { TrophiesViewModel(get(), get()) }
    viewModel { YouViewModel(get(), get(), get()) }
    viewModel { YearViewModel(get(), get(), streets = get()) }
    viewModel { JourneyViewModel(get(), get(), get()) }
    viewModel { ActivitiesViewModel(get(), get(), streets = get(), story = get()) }
    viewModelOf(::ImportViewModel)
    viewModel { AddActivityViewModel(get(), get()) }
    viewModel { FindPeopleViewModel(get(), get()) }
    viewModelOf(::PrivacyViewModel)
    viewModel { (id: String) -> PersonViewModel(id, get(), get()) }
    viewModel { (id: String, followers: Boolean) -> PeopleListViewModel(id, followers, get()) }
    single { CrashReports(getOrNull(), get()) }
    viewModel { (id: String) -> ActivityDetailViewModel(id, get(), get(), shoeRepo = get(), story = get(), gym = get(), streets = get(), games = get(), town = get(), recorder = get()) }
    viewModelOf(::ShoesViewModel)
    viewModel { (area: String?) -> StreetRouteViewModel(get(), get(), get(), area) }
    viewModel { TerritoryViewModel(get(), get(), news = get(), gps = getOrNull()) }
    viewModel { StreetsViewModel(get(), get()) }
    viewModel { TownViewModel(get(), get(), widgets = getOrNull(), locked = get<PlusBook>().locked) { loop -> get<RunRecorder>().followWay(loop?.line, loop?.streets.orEmpty(), loop?.saves.orEmpty()) } }
    viewModel { (name: String) -> StreetViewModel(name, get()) }
    single { GymDrafts() }
    viewModel { GymViewModel(get(), get(), get()) }
    viewModel { (id: String) -> GymEditViewModel(id, get(), get(), get(), get()) }
    viewModelOf(::AdviceViewModel)
    viewModel { CalendarViewModel(get(), get(), reminders = get(), widgets = getOrNull()) }
    // The platform gives the Notifier (see initKoin's callers). Made at start, so signing out clears the reminders,
    // and the home screen widget stops showing that account's day. Widgets are Android's only, for now.
    single(createdAtStart = true) {
        MorningReminders(get(), get(), get(), get(), activities = get(), sky = get()).also { r ->
            val widgets = getOrNull<HomeWidgets>()
            get<SessionManager>().onSignOut { r.clear(); get<RunRecorder>().leave(); get<RunNews>().forget(); get<RunArrivals>().forget(); get<RivalNews>().forget(); get<FollowNews>().forget(); get<HealthBook>().leave(); get<PeoplePhotos>().forget(); get<WeekBook>().forget(); get<SeasonBook>().forget(); get<PlusBook>().forget(); get<StreetNews>().forget(); get<GymDrafts>().forget(); get<TrophyBook>().forget(); get<RankBook>().forget(); get<YearSeen>().see(null); get<WelcomeBook>().expect(false); get<TermsBook>().forget(); get<SkyModel>().forget(); get<RunPhotos>().forget(); widgets?.update() }
        }
    }
    single { RunNews(get(), get(), get(), training = get(), profiles = get(), journeys = get()) }
    single { RunArrivals(get(), get()) }
    viewModelOf(::ArrivedViewModel)
    viewModel { (id: String) ->
        val news = get<RunNews>()
        AfterRunViewModel(id, get(), get(), get<ProfileRepository>().observe().map { it?.unitSystem }) { run, all, units -> (if (run.sport == Sport.RUNNING) news.special(run, all, units) else null) ?: news.joke(run) }
    }
    single { RivalNews(get(), get(), get()) }
    single { HealthBook(get(), get(), get(), get()) }
    viewModelOf(::HealthViewModel)
    single { FollowNews(get(), get(), get()) }
    single { PeoplePhotos(get()) }
    single { WeekBook(get(), get()) }
    viewModel { (monday: LocalDate) -> WeekViewModel(monday, get(), get()) }
    viewModelOf(::WonAwardsViewModel)
    viewModelOf(::SafetyLinkViewModel)
    single { StreetNews(get(), get(), get()) }
    single { TrophyBook(get(), get(), get(), streets = get()) }
    single { RankBook(get(), get(), locked = get<PlusBook>().locked) }
    single { SeasonBook(get(), get(), locked = get<PlusBook>().locked) }
    viewModel { (start: LocalDate) -> SeasonViewModel(start, get(), get(), get()) }
    viewModelOf(::RankViewModel)
    viewModelOf(::TownRankViewModel)
    // Android's worker and iOS's background refresh run it, and a push where there is one.
    single {
        val session = get<SessionManager>()
        BackgroundCheck({ session.state.value is SessionState.SignedIn }, get(), get(), get(), get(), rival = get(), streets = get(), follows = get(), widgets = getOrNull(), forecast = { get<SkyModel>().updateForecast() }, recordings = { get<RunRecorder>().catchUp() })
    }
    single { SkyModel(get(), get(), get(), onForecast = { get<MorningReminders>().refreshQuietly() }) }
    single { RunPhotos(get()) }
    single { TodayWidget(get(), get(), get()) }
    viewModelOf(::ReminderViewModel)
    viewModel { (id: String) -> WorkoutViewModel(id, get(), get(), get()) }
    // Any may be null: a new workout has a day and a start, an existing one an id. Told apart by type.
    viewModel { p ->
        WorkoutEditorViewModel(
            p.getOrNull<String>(), p.getOrNull<LocalDate>(), get(), get(),
            start = p.getOrNull<WorkoutStart>() ?: WorkoutStart.BLANK,
            paces = KnownPaces(get(), get()),
        )
    }
    viewModel { (id: String) -> PlanViewModel(id, get(), get()) }
    viewModel { (id: String) -> RaceViewModel(id, get(), get(), get(), get(), letters = get()) }
    viewModelOf(::PlansViewModel)
    viewModel { PlanDraftViewModel(get(), get(), get()) }
}

/** Called once per process: from Application.onCreate on Android, from MainViewController on iOS. */
fun initKoin(config: ApiConfig, platform: KoinAppDeclaration = {}): KoinApplication = startKoin {
    MapStyle.server = config.baseUrl
    ServerLinks.server = config.baseUrl
    platform()
    modules(platformDataModule(), dataModule(config), sharedModule, module { single { AppVersion(config.version) } })
}.also { it.koin.run { Hours.start(get(), getOrNull()) } }
