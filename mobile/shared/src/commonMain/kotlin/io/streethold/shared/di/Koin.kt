package io.streethold.shared.di

import io.streethold.contracts.api.activity.Sport
import io.streethold.data.api.ApiConfig
import io.streethold.data.auth.SessionManager
import io.streethold.data.di.dataModule
import io.streethold.data.di.platformDataModule
import io.streethold.domain.ProfileRepository
import io.streethold.domain.ResetPasswordUseCase
import io.streethold.domain.SessionState
import io.streethold.shared.AppViewModel
import io.streethold.shared.CrashReports
import io.streethold.shared.Hours
import io.streethold.shared.ServerLinks
import io.streethold.shared.activities.ActivitiesViewModel
import io.streethold.shared.activities.ActivityDetailViewModel
import io.streethold.shared.activities.AddActivityViewModel
import io.streethold.shared.activities.AfterRunViewModel
import io.streethold.shared.activities.ArrivedViewModel
import io.streethold.shared.activities.ImportViewModel
import io.streethold.shared.activities.MapStyle
import io.streethold.shared.activities.RunPhotos
import io.streethold.shared.auth.AllowBook
import io.streethold.shared.auth.ForgotViewModel
import io.streethold.shared.auth.LoginViewModel
import io.streethold.shared.auth.RegisterViewModel
import io.streethold.shared.auth.WelcomeBook
import io.streethold.shared.auth.WelcomeViewModel
import io.streethold.shared.calendar.AdviceViewModel
import io.streethold.shared.calendar.CalendarViewModel
import io.streethold.shared.calendar.GarminSendingViewModel
import io.streethold.shared.calendar.KnownPaces
import io.streethold.shared.calendar.PlanDraftViewModel
import io.streethold.shared.calendar.PlanViewModel
import io.streethold.shared.calendar.PlansViewModel
import io.streethold.shared.calendar.RaceViewModel
import io.streethold.shared.calendar.WorkoutEditorViewModel
import io.streethold.shared.calendar.WorkoutStart
import io.streethold.shared.calendar.WorkoutViewModel
import io.streethold.shared.friends.FindPeopleViewModel
import io.streethold.shared.friends.FriendsViewModel
import io.streethold.shared.friends.NoticesViewModel
import io.streethold.shared.friends.PeopleListViewModel
import io.streethold.shared.friends.PeoplePhotos
import io.streethold.shared.friends.PersonViewModel
import io.streethold.shared.friends.PrivacyViewModel
import io.streethold.shared.gym.GymDrafts
import io.streethold.shared.gym.GymEditViewModel
import io.streethold.shared.health.HealthBook
import io.streethold.shared.health.HealthViewModel
import io.streethold.shared.home.FirstTab
import io.streethold.shared.home.HomeNews
import io.streethold.shared.home.HomeViewModel
import io.streethold.shared.home.YearSeen
import io.streethold.shared.legal.AgreeViewModel
import io.streethold.shared.legal.TermsBook
import io.streethold.shared.plus.PlusBook
import io.streethold.shared.plus.PlusViewModel
import io.streethold.shared.profile.AppVersion
import io.streethold.shared.profile.GarminViewModel
import io.streethold.shared.profile.IntervalsViewModel
import io.streethold.shared.profile.MyAccountViewModel
import io.streethold.shared.profile.PhotoViewModel
import io.streethold.shared.profile.ProfileViewModel
import io.streethold.shared.progress.ProgressViewModel
import io.streethold.shared.progress.YearViewModel
import io.streethold.shared.progress.YouViewModel
import io.streethold.shared.rank.RankBook
import io.streethold.shared.rank.RankViewModel
import io.streethold.shared.rank.TownRankViewModel
import io.streethold.shared.rank.WeekBook
import io.streethold.shared.rank.WeekViewModel
import io.streethold.shared.record.RecordViewModel
import io.streethold.shared.record.RunRecorder
import io.streethold.shared.reminders.BackgroundCheck
import io.streethold.shared.reminders.MorningReminders
import io.streethold.shared.reminders.NoticeNews
import io.streethold.shared.reminders.ReminderViewModel
import io.streethold.shared.reminders.RunArrivals
import io.streethold.shared.reminders.RunNews
import io.streethold.shared.reminders.StreetNews
import io.streethold.shared.safety.SafetyLinkViewModel
import io.streethold.shared.safety.SafetyViewModel
import io.streethold.shared.shoes.ShoesViewModel
import io.streethold.shared.sky.SkyModel
import io.streethold.shared.streets.StreetRouteViewModel
import io.streethold.shared.streets.StreetsViewModel
import io.streethold.shared.streets.TerritoryViewModel
import io.streethold.shared.town.StreetViewModel
import io.streethold.shared.town.TownViewModel
import io.streethold.shared.trophies.TrophiesViewModel
import io.streethold.shared.trophies.TrophyBook
import io.streethold.shared.widget.HomeWidgets
import io.streethold.shared.widget.TodayWidget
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
    viewModel { HomeViewModel(get(), get(), get(), get(), offlineCopies = get(), progress = get(), reminders = get(), widgets = getOrNull(), news = get(), trophies = get(), yearSeen = get(), weeks = get(), recorder = get(), ranks = get()) }
    single { RunRecorder(get(), get(), get(), get(), voice = getOrNull(), strap = getOrNull(), settings = get(), games = get(), safety = get()) }
    viewModel { RecordViewModel(get(), get(), get(), get(), getOrNull(), get()) }
    single { YearSeen(get()) }
    viewModelOf(::LoginViewModel)
    viewModel { RegisterViewModel(get(), get()) }
    viewModel { (email: String) -> ForgotViewModel(ResetPasswordUseCase(get()), email) }
    single { WelcomeBook(get()) }
    single { AllowBook(get()) }
    single { TermsBook(get(), get()) }
    viewModelOf(::AgreeViewModel)
    viewModelOf(::SafetyViewModel)
    viewModelOf(::WelcomeViewModel)
    viewModel { FriendsViewModel(get(), get(), get(), get(), ranks = get()) }
    single { PlusBook(get(), getOrNull(), get(), onTrial = { get<MorningReminders>().refreshQuietly() }) }
    single { HomeNews(get(), get()) }
    single { FirstTab(get()) }
    viewModel { PlusViewModel(get(), getOrNull()) }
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
    viewModel { ActivitiesViewModel(get(), get(), streets = get(), story = get()) }
    viewModelOf(::ImportViewModel)
    viewModel { AddActivityViewModel(get(), get()) }
    viewModelOf(::FindPeopleViewModel)
    viewModelOf(::NoticesViewModel)
    viewModelOf(::PrivacyViewModel)
    viewModel { (id: String) -> PersonViewModel(id, get(), get()) }
    viewModel { (id: String, followers: Boolean) -> PeopleListViewModel(id, followers, get()) }
    single { CrashReports(getOrNull(), get()) }
    viewModel { (id: String) -> ActivityDetailViewModel(id, get(), get(), shoeRepo = get(), story = get(), gym = get(), streets = get(), games = get(), recorder = get()) }
    viewModelOf(::ShoesViewModel)
    viewModel { (area: String?) -> StreetRouteViewModel(get(), get(), get(), area) }
    viewModel { TerritoryViewModel(get(), get(), news = get(), gps = getOrNull()) }
    viewModel { StreetsViewModel(get(), get()) }
    viewModel { TownViewModel(get(), get(), widgets = getOrNull(), locked = get<PlusBook>().locked) { loop -> get<RunRecorder>().followWay(loop?.line, loop?.streets.orEmpty(), loop?.saves.orEmpty()) } }
    viewModel { (name: String) -> StreetViewModel(name, get()) }
    single { GymDrafts() }
    viewModel { (id: String) -> GymEditViewModel(id, get(), get(), get(), get()) }
    viewModelOf(::AdviceViewModel)
    viewModel { CalendarViewModel(get(), get(), reminders = get(), widgets = getOrNull()) }
    // The platform gives the Notifier (see initKoin's callers). Made at start, so signing out clears the reminders,
    // and the home screen widget stops showing that account's day. Widgets are Android's only, for now.
    single(createdAtStart = true) {
        MorningReminders(get(), get(), get(), get(), activities = get(), sky = get()).also { r ->
            val widgets = getOrNull<HomeWidgets>()
            get<SessionManager>().onSignOut { r.clear(); get<RunRecorder>().leave(); get<RunNews>().forget(); get<RunArrivals>().forget(); get<NoticeNews>().forget(); get<HomeNews>().forget(); get<FirstTab>().forget(); get<HealthBook>().leave(); get<PeoplePhotos>().forget(); get<WeekBook>().forget(); get<PlusBook>().forget(); get<StreetNews>().forget(); get<GymDrafts>().forget(); get<TrophyBook>().forget(); get<RankBook>().forget(); get<YearSeen>().see(null); get<WelcomeBook>().expect(false); get<TermsBook>().forget(); get<SkyModel>().forget(); get<RunPhotos>().forget(); widgets?.update() }
        }
    }
    single { RunNews(get(), get(), get(), training = get(), profiles = get()) }
    single { RunArrivals(get(), get()) }
    viewModelOf(::ArrivedViewModel)
    viewModel { (id: String) ->
        val news = get<RunNews>()
        AfterRunViewModel(id, get(), get(), get<ProfileRepository>().observe().map { it?.unitSystem }) { run, all, units -> (if (run.sport == Sport.RUNNING) news.special(run, all, units) else null) ?: news.joke(run) }
    }
    single { HealthBook(get(), get(), get(), get()) }
    viewModelOf(::HealthViewModel)
    single { NoticeNews(get(), get(), get()) }
    single { PeoplePhotos(get()) }
    single { WeekBook(get(), get()) }
    viewModel { (monday: LocalDate) -> WeekViewModel(monday, get(), get()) }
    viewModelOf(::SafetyLinkViewModel)
    single { StreetNews(get(), get(), get()) }
    single { TrophyBook(get(), get(), get(), streets = get()) }
    single { RankBook(get(), get(), locked = get<PlusBook>().locked) }
    viewModelOf(::RankViewModel)
    viewModelOf(::TownRankViewModel)
    // Android's worker and iOS's background refresh run it, and a push where there is one.
    single {
        val session = get<SessionManager>()
        BackgroundCheck({ session.state.value is SessionState.SignedIn }, get(), get(), get(), get(), streets = get(), notices = get(), widgets = getOrNull(), forecast = { get<SkyModel>().updateForecast() }, recordings = { get<RunRecorder>().catchUp() })
    }
    single { SkyModel(get(), get(), get(), onForecast = { get<MorningReminders>().refreshQuietly() }) }
    single { RunPhotos(get()) }
    single { TodayWidget(get(), get(), get()) }
    viewModelOf(::ReminderViewModel)
    viewModel { (id: String) -> WorkoutViewModel(id, get(), get(), get(), gym = get()) }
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
