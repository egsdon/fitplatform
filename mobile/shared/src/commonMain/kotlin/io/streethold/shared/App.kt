package io.streethold.shared

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.streethold.contracts.api.activity.Sport
import io.streethold.contracts.api.plan.PlanFocus
import io.streethold.contracts.api.plan.TrainingGoal
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitTheme
import io.streethold.designsystem.LocalSky
import io.streethold.designsystem.sinksWhenPressed
import io.streethold.domain.ErrorWords
import io.streethold.domain.ReminderSettings
import io.streethold.domain.ServerClock
import io.streethold.domain.SessionState
import io.streethold.shared.activities.ActivitiesPanes
import io.streethold.shared.activities.ActivityDetailScreen
import io.streethold.shared.activities.AddActivityScreen
import io.streethold.shared.activities.AfterRunScreen
import io.streethold.shared.activities.ArrivedSheet
import io.streethold.shared.activities.ArrivedViewModel
import io.streethold.shared.auth.AllowBook
import io.streethold.shared.auth.AllowScreen
import io.streethold.shared.auth.FirstOpenScreen
import io.streethold.shared.auth.ForgotScreen
import io.streethold.shared.auth.LoginScreen
import io.streethold.shared.auth.RegisterScreen
import io.streethold.shared.auth.WelcomeBook
import io.streethold.shared.auth.WelcomeScreen
import io.streethold.shared.calendar.CalendarScreen
import io.streethold.shared.calendar.NewWorkoutScreen
import io.streethold.shared.calendar.PlanDraftScreen
import io.streethold.shared.calendar.PlanHistoryScreen
import io.streethold.shared.calendar.PlanScreen
import io.streethold.shared.calendar.PlansScreen
import io.streethold.shared.calendar.RaceScreen
import io.streethold.shared.calendar.WorkoutEditorScreen
import io.streethold.shared.calendar.WorkoutScreen
import io.streethold.shared.calendar.WorkoutStart
import io.streethold.shared.friends.CrewScreen
import io.streethold.shared.friends.FindPeopleScreen
import io.streethold.shared.friends.FriendsScreen
import io.streethold.shared.friends.NoticesScreen
import io.streethold.shared.friends.PeopleListScreen
import io.streethold.shared.friends.PersonScreen
import io.streethold.shared.friends.PrivacyScreen
import io.streethold.shared.gym.GymEditScreen
import io.streethold.shared.health.HealthBook
import io.streethold.shared.home.FirstTab
import io.streethold.shared.home.HomeNews
import io.streethold.shared.legal.AgreeScreen
import io.streethold.shared.legal.CreditsScreen
import io.streethold.shared.legal.LegalScreen
import io.streethold.shared.legal.SoftwareScreen
import io.streethold.shared.legal.TermsBook
import io.streethold.shared.plus.PlusBook
import io.streethold.shared.plus.PlusScreen
import io.streethold.shared.profile.AccountScreen
import io.streethold.shared.profile.ProfileScreen
import io.streethold.shared.profile.SettingsScreen
import io.streethold.shared.profile.WatchSetupScreen
import io.streethold.shared.progress.BodyScreen
import io.streethold.shared.progress.YearScreen
import io.streethold.shared.progress.YouScreen
import io.streethold.shared.progress.YouWays
import io.streethold.shared.rank.LeaderboardScreen
import io.streethold.shared.rank.RankScreen
import io.streethold.shared.rank.WeekBook
import io.streethold.shared.rank.WeekScreen
import io.streethold.shared.record.RecordScreen
import io.streethold.shared.record.RecordingStrip
import io.streethold.shared.record.RunRecorder
import io.streethold.shared.reminders.RunArrivals
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.error_code
import io.streethold.shared.resources.error_fields
import io.streethold.shared.resources.error_gone
import io.streethold.shared.resources.error_offline
import io.streethold.shared.resources.error_signed_out
import io.streethold.shared.resources.error_unknown
import io.streethold.shared.resources.feed_new
import io.streethold.shared.resources.record_run
import io.streethold.shared.resources.tab_feed
import io.streethold.shared.resources.tab_home
import io.streethold.shared.resources.tab_plan
import io.streethold.shared.resources.tab_town
import io.streethold.shared.resources.tab_you
import io.streethold.shared.safety.BlockedScreen
import io.streethold.shared.shoes.ShoesScreen
import io.streethold.shared.sky.SkyModel
import io.streethold.shared.streets.StreetRouteScreen
import io.streethold.shared.streets.StreetsScreen
import io.streethold.shared.streets.TerritoryScreen
import io.streethold.shared.town.StreetScreen
import io.streethold.shared.town.TownScreen
import io.streethold.shared.trophies.TrophiesScreen
import io.streethold.shared.ui.Opening
import io.streethold.shared.ui.TestTags
import io.streethold.shared.ui.TownLights
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable data object FirstOpenRoute
@Serializable data object LoginRoute
@Serializable data object RegisterRoute
@Serializable data class ForgotRoute(val email: String)
@Serializable data object TownRoute
@Serializable data class StreetRoute(val name: String)
@Serializable data object FeedRoute
/** Only your own. */
@Serializable data object RunsRoute
@Serializable data class ActivityDetailRoute(val id: String, /** Opens ready to change its title and photos. */ val edit: Boolean = false)

/** What a run brought, once it is done. */
@Serializable data class AfterRunRoute(val id: String)
@Serializable data object CalendarRoute
@Serializable data class WorkoutRoute(val id: String)

/** A new workout on [date] (ISO), beginning as [start] (a WorkoutStart), or the planned workout [id]'s steps. */
@Serializable data class WorkoutEditorRoute(val id: String? = null, val date: String? = null, val start: String? = null)

/** What kind of workout to make for [date] (ISO). */
@Serializable data class NewWorkoutRoute(val date: String)
@Serializable data class PlanRoute(val id: String)
@Serializable data class RaceRoute(val planId: String)
@Serializable data object PlansRoute
@Serializable data object PlanHistoryRoute
/** [goal]: a TrainingGoal picked already, and [focus] the PlanFocus of one without a race. */
@Serializable data class NewPlanRoute(val goal: String? = null, val focus: String? = null)
@Serializable data object YouRoute
@Serializable data object BodyRoute
@Serializable data object ShoesRoute
@Serializable data class YearRoute(/** Whose video to play at once. */ val watch: Int? = null)
@Serializable data object StreetsRoute
@Serializable data class StreetRouteRoute(val area: String? = null)
@Serializable data class TerritoryRoute(/** The one to open on. */ val area: String? = null)
@Serializable data object RecordRoute
@Serializable data class GymEditRoute(val id: String)
@Serializable data object TrophiesRoute
@Serializable data object RankRoute
@Serializable data object LeaderboardRoute
@Serializable data class WeekRoute(/** Its Monday. */ val monday: String)
@Serializable data object PeopleRoute
@Serializable data object CrewRoute
@Serializable data object FindPeopleRoute
@Serializable data object NoticesRoute
@Serializable data class PersonRoute(val id: String)
@Serializable data class PeopleListRoute(val id: String, val followers: Boolean)
@Serializable data object PrivacyRoute
@Serializable data object AddActivityRoute
@Serializable data object SettingsRoute
@Serializable data object PlusRoute
@Serializable data object WatchSetupRoute

@Serializable data object LegalRoute
@Serializable data object BlockedRoute
@Serializable data object CreditsRoute
@Serializable data object SoftwareRoute
@Serializable data object ProfileRoute
@Serializable data object AccountRoute

/** A tab: [title] is what it says, in the reader's language; [key] names it for the UI tests, in any language. */
private enum class Tab(val route: Any, val routeClass: KClass<*>, val key: String, val title: StringResource, val icon: ImageVector) {
    PLAN(CalendarRoute, CalendarRoute::class, "Plan", Res.string.tab_plan, FitIcons.Calendar),
    FEED(FeedRoute, FeedRoute::class, "Feed", Res.string.tab_feed, FitIcons.Activity),
    TOWN(TownRoute, TownRoute::class, "Town", Res.string.tab_town, FitIcons.Town),
    YOU(YouRoute, YouRoute::class, "You", Res.string.tab_you, FitIcons.Profile),
}

private fun Tab.title(onPlan: Boolean): StringResource = if (this == Tab.PLAN && !onPlan) Res.string.tab_home else title

/** Root composable shared by Android and iOS. */
@Composable
fun App() {
    val vm = koinViewModel<AppViewModel>()
    val session by vm.session.collectAsStateWithLifecycle()
    val sky = koinInject<SkyModel>()
    val now by sky.now.collectAsStateWithLifecycle()
    // Always dark, whatever the phone is set to: the page is the ground under the sky of the hour.
    ErrorWording()
    FitTheme {
        CompositionLocalProvider(LocalSky provides now) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            TownLights(session) { shown -> when (shown) {
                SessionState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                SessionState.SignedOut -> AuthFlow()
                is SessionState.SignedIn -> {
                    val welcome = koinInject<WelcomeBook>()
                    val due by welcome.due.collectAsStateWithLifecycle()
                    // Outlives the welcome page, which saves the units on its way out.
                    val scope = rememberCoroutineScope()
                    val terms = koinInject<TermsBook>()
                    val agree by terms.due.collectAsStateWithLifecycle()
                    LaunchedEffect(terms, due) { terms.check(new = due) }
                    val toAllow by koinInject<AllowBook>().due.collectAsStateWithLifecycle()
                    when {
                        agree -> AgreeScreen()
                        due -> WelcomeScreen(scope)
                        toAllow -> AllowScreen()
                        else -> MainShell()
                    }
                }
            } }
            Opening(ready = session != SessionState.Loading)
        } }
    }
}

/** What went wrong, in the phone's language: the app's own words for it, and the server's. */
@Composable
private fun ErrorWording() {
    val words = ErrorWords(
        offline = stringResource(Res.string.error_offline),
        signedOut = stringResource(Res.string.error_signed_out),
        code = stringResource(Res.string.error_code),
        fields = stringResource(Res.string.error_fields),
        gone = stringResource(Res.string.error_gone),
        unknown = stringResource(Res.string.error_unknown),
    )
    // Read a moment after the first frame, and empty until then.
    LaunchedEffect(words) { if (words.offline.isNotEmpty()) ErrorWords.now = words }
    ServerWording()
}

@Composable
private fun AuthFlow() {
    val nav = rememberNavController()
    // A notification about the account that was signed out.
    LaunchedEffect(Unit) { AppLinks.pageOpened() }
    val invite by AppLinks.invite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) { if (invite != null) nav.navigate(RegisterRoute) { launchSingleTop = true } }
    val settings = koinInject<ReminderSettings>()
    val start: Any = remember { if (settings.firstOpenDue()) FirstOpenRoute else LoginRoute }
    fun from(page: Any) {
        settings.firstOpened()
        nav.navigate(page) { launchSingleTop = true }
    }
    NavHost(nav, startDestination = start, enterTransition = { Enter }, exitTransition = { Exit }) {
        composable<FirstOpenRoute> { FirstOpenScreen(onCreateAccount = { from(RegisterRoute) }, onSignIn = { from(LoginRoute) }) }
        composable<LoginRoute> { LoginScreen(onCreateAccount = { nav.navigate(RegisterRoute) }, onForgot = { nav.navigate(ForgotRoute(it)) }) }
        composable<ForgotRoute> { ForgotScreen(it.toRoute<ForgotRoute>().email, onBackToLogin = { nav.popBackStack() }) }
        composable<RegisterRoute> {
            // From the first page there is no sign-in to go back to.
            RegisterScreen(onBackToLogin = { if (!nav.popBackStack(LoginRoute, inclusive = false)) nav.navigate(LoginRoute) { launchSingleTop = true } })
        }
    }
}

/** One page gives way to the next quickly: nothing slides, the maps and panels are in the same place on most. */
private val Enter = fadeIn(tween(160))
private val Exit = fadeOut(tween(160))

/** The first tab is Plan while a plan runs, and Home without one. */
@Composable
private fun MainShell() {
    val tab = koinInject<FirstTab>()
    LaunchedEffect(tab) { tab.look(ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date) }
    val onPlan by tab.onPlan.collectAsStateWithLifecycle()
    onPlan?.let { MainShell(it) }
}

@Composable
private fun MainShell(onPlan: Boolean) {
    val sky = koinInject<SkyModel>()
    // Signed in: the dark town is behind them, also where they came by an invite or an older version.
    val settings = koinInject<ReminderSettings>()
    LaunchedEffect(settings) { settings.firstOpened() }
    val owner = LocalLifecycleOwner.current
    // Only while the app is in front: the hour, and the weather where the last run was.
    LaunchedEffect(sky, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { sky.follow() } }
    val nav = rememberNavController()
    // Whatever needs Plus leads to its page.
    val plus = koinInject<PlusBook>()
    LaunchedEffect(plus, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { plus.refresh() } }
    val crashes = koinInject<CrashReports>()
    LaunchedEffect(crashes) { crashes.send() }
    val news = koinInject<HomeNews>()
    LaunchedEffect(news, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { news.follow() } }
    val plusAsked by plus.asked.collectAsStateWithLifecycle()
    LaunchedEffect(plusAsked) {
        if (plusAsked) {
            plus.shown()
            nav.navigate(PlusRoute) { launchSingleTop = true }
        }
    }
    val invite by AppLinks.invite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) { if (invite != null) nav.showPeople() }
    val page by AppLinks.page.collectAsStateWithLifecycle()
    LaunchedEffect(page) {
        val to = page ?: return@LaunchedEffect
        // Started by the tap: the pages aren't there yet.
        nav.currentBackStack.first { it.isNotEmpty() }
        AppLinks.pageOpened()
        nav.open(to, plus)
    }
    // What a new account came for opens once.
    val welcome = koinInject<WelcomeBook>()
    LaunchedEffect(nav) {
        val choice = welcome.take() ?: return@LaunchedEffect
        if (choice.plan) nav.navigate(NewPlanRoute(choice.goal?.name)) else nav.showPeople()
    }
    val health = koinInject<HealthBook>()
    LifecycleResumeEffect(health) {
        val look = lifecycleScope.launch { health.look() }
        onPauseOrDispose { look.cancel() }
    }
    val arrivals = koinViewModel<ArrivedViewModel>()
    val arrived by arrivals.arrived.collectAsStateWithLifecycle()
    val newInFeed by arrivals.inFeed.collectAsStateWithLifecycle()
    val recording by koinInject<RunRecorder>().state.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStack.collectAsStateWithLifecycle()
    // The tab of the nearest tab screen in the back stack: a run opened from the plan keeps Plan selected.
    val current = backStack.lastOrNull { it.tab() != null }?.tab() ?: Tab.PLAN
    // Town is part of Plus: gone with it, also from under whoever is on it.
    val locked by plus.locked.collectAsStateWithLifecycle()
    LaunchedEffect(locked, current) { if (locked && current == Tab.TOWN) nav.selectTab(Tab.PLAN, current) }
    // A page opened from a tab has the whole screen, with its own way back.
    val onTab = backStack.lastOrNull()?.let { it.tab() != null } ?: true

    BoxWithConstraints(Modifier.fillMaxSize()) {
        MainShellLayout(nav, onPlan, if (locked) Tab.entries - Tab.TOWN else Tab.entries, current, onTab, wide = maxWidth >= 600.dp, newInFeed, recording.active && backStack.lastOrNull()?.destination?.hasRoute(RecordRoute::class) == false)
    }
    val here = backStack.lastOrNull()
    val shown = when {
        here == null -> null
        here.destination.hasRoute(ActivityDetailRoute::class) -> here.toRoute<ActivityDetailRoute>().id
        here.destination.hasRoute(AfterRunRoute::class) -> here.toRoute<AfterRunRoute>().id
        else -> null
    }
    val run = arrived
    when {
        run == null -> Unit
        // Opened from its notification: greeted there.
        shown == run.run.id -> LaunchedEffect(run) { arrivals.greeted() }
        here != null && onTab && page == null && !recording.active -> ArrivedSheet(
            run,
            onSee = { nav.navigate(if (run.run.sport == Sport.RUNNING && run.run.polyline != null) AfterRunRoute(run.run.id) else ActivityDetailRoute(run.run.id)) },
            onAdd = { nav.navigate(ActivityDetailRoute(run.run.id, edit = true)) },
            onDismiss = arrivals::greeted,
        )
    }
}

/** The page a notification is about. */
private fun NavHostController.open(page: AppPage, plus: PlusBook) {
    val about = page.about.orEmpty()
    when (page.kind) {
        AppPage.Kind.RUN -> navigate(ActivityDetailRoute(about))
        AppPage.Kind.WORKOUT -> navigate(WorkoutRoute(about))
        AppPage.Kind.WEEK -> navigate(WeekRoute(about))
        AppPage.Kind.FRIENDS -> showPeople()
        AppPage.Kind.PEOPLE -> navigate(FindPeopleRoute) { launchSingleTop = true }
        AppPage.Kind.NOTICES -> navigate(NoticesRoute) { launchSingleTop = true }
        AppPage.Kind.STREETS -> plus.need { navigate(TerritoryRoute()) { launchSingleTop = true } }
        AppPage.Kind.PLUS -> navigate(PlusRoute) { launchSingleTop = true }
    }
}

private fun NavBackStackEntry.tab(): Tab? = Tab.entries.firstOrNull { destination.hasRoute(it.routeClass) }

@Composable
private fun MainShellLayout(nav: NavHostController, onPlan: Boolean, tabs: List<Tab>, current: Tab, onTab: Boolean, wide: Boolean, newInFeed: Int, /** Something is being recorded, on a page that isn't shown. */ recording: Boolean) {
    val setUpWatch: () -> Unit = { nav.navigate(WatchSetupRoute) { launchSingleTop = true } }
    val openPerson: (String) -> Unit = { id -> nav.navigate(PersonRoute(id)) }
    val openPrivacy: () -> Unit = { nav.navigate(PrivacyRoute) { launchSingleTop = true } }
    val findPeople: () -> Unit = { nav.navigate(FindPeopleRoute) { launchSingleTop = true } }
    val openWeek: (LocalDate) -> Unit = { nav.navigate(WeekRoute("$it")) { launchSingleTop = true } }
    val openBoard: () -> Unit = { nav.navigate(LeaderboardRoute) { launchSingleTop = true } }
    val lastWeek = koinInject<WeekBook>()
    // Territory, the ways through town and the ranks are part of Plus.
    val plus = koinInject<PlusBook>()
    val openRank: () -> Unit = { plus.need { nav.navigate(RankRoute) { launchSingleTop = true } } }
    val openSettings: () -> Unit = { nav.navigate(SettingsRoute) { launchSingleTop = true } }
    val openTown: () -> Unit = { nav.navigate(StreetsRoute) { launchSingleTop = true } }
    val openArea: (String?) -> Unit = { area -> plus.need { nav.navigate(TerritoryRoute(area)) { launchSingleTop = true } } }
    // Without Plus, the map of the streets you ran.
    val openMap: () -> Unit = { if (plus.locked.value) openTown() else openArea(null) }
    val openStreet: (String) -> Unit = { plus.need { nav.navigate(StreetRoute(it)) { launchSingleTop = true } } }
    val openWay: (String?) -> Unit = { area -> plus.need { nav.navigate(StreetRouteRoute(area)) { launchSingleTop = true } } }
    val record: () -> Unit = { nav.navigate(RecordRoute) { launchSingleTop = true } }
    val recorder = koinInject<RunRecorder>()
    // Wherever you like: also after a loop was looked at. While something is recorded, back to it.
    val run: () -> Unit = {
        if (!recorder.state.value.active) recorder.followWay(null)
        record()
    }
    val addActivity: () -> Unit = { nav.navigate(AddActivityRoute) { launchSingleTop = true } }
    val runs: @Composable (mine: Boolean, onBack: (() -> Unit)?) -> Unit = { mine, onBack ->
        ActivitiesPanes(
            mine = mine, onBack = onBack, onOpenArea = openArea, onOpenPeople = { nav.showPeople() }, onOpenPerson = openPerson, onRecord = record, onOpenStreets = openTown,
            onEdit = { id -> nav.navigate(ActivityDetailRoute(id, edit = true)) }, onOpen = { id -> nav.navigate(ActivityDetailRoute(id)) },
            onWriteGym = { id -> nav.navigate(GymEditRoute(id)) { launchSingleTop = true } },
        )
    }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        NavHost(nav, startDestination = Tab.PLAN.route, modifier = modifier, enterTransition = { Enter }, exitTransition = { Exit }) {
            composable<TownRoute> {
                TownScreen(
                    onOpenMap = openMap,
                    onOpenStreet = openStreet,
                    onOpenWorkout = { id -> nav.navigate(WorkoutRoute(id)) },
                    onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) },
                    onNewPlan = { nav.navigate(NewPlanRoute()) },
                    onRecord = record,
                    onOpenRank = openRank,
                    onOpenTrophies = { nav.navigate(TrophiesRoute) { launchSingleTop = true } },
                    onSetUpWatch = setUpWatch,
                )
            }
            composable<StreetRoute> { entry -> StreetScreen(entry.toRoute<StreetRoute>().name, onBack = { nav.popIfOn(StreetRoute::class) }, onWay = openWay) }
            composable<FeedRoute> {
                val arrivals = koinInject<RunArrivals>()
                val owner = LocalLifecycleOwner.current
                // Looked at: the tab counts them no longer.
                LaunchedEffect(arrivals, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { arrivals.newInFeed.collect(arrivals::seenInFeed) } }
                runs(false, null)
            }
            composable<RunsRoute> { runs(true) { nav.popIfOn(RunsRoute::class) } }
            composable<ActivityDetailRoute> { entry ->
                ActivityDetailScreen(
                    entry.toRoute<ActivityDetailRoute>().id,
                    edit = entry.toRoute<ActivityDetailRoute>().edit,
                    onBack = { nav.popIfOn(ActivityDetailRoute::class) },
                    onOpenActivity = { other -> nav.navigate(ActivityDetailRoute(other)) },
                    onOpenStreets = { nav.navigate(StreetsRoute) { launchSingleTop = true } },
                    onRecord = { nav.navigate(RecordRoute) { launchSingleTop = true } },
                    onWriteGym = { nav.navigate(GymEditRoute(entry.toRoute<ActivityDetailRoute>().id)) { launchSingleTop = true } },
                )
            }
            composable<CalendarRoute> {
                CalendarScreen(
                    onOpenWorkout = { id -> nav.navigate(WorkoutRoute(id)) },
                    onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) },
                    onOpenPlan = { id -> nav.navigate(PlanRoute(id)) },
                    onNewPlan = { aim -> nav.navigate(NewPlanRoute(aim.goal.name, aim.focus?.name)) },
                    onAllPlans = { nav.navigate(PlansRoute) },
                    onNewWorkout = { date -> nav.navigate(NewWorkoutRoute(date.toString())) },
                    onRecord = record,
                    onOpenRace = { id -> nav.navigate(RaceRoute(id)) { launchSingleTop = true } },
                    onOpenWeek = openWeek,
                    onWatchYear = { year -> nav.navigate(YearRoute(year)) { launchSingleTop = true } },
                    onOpenSettings = openSettings,
                    onOpenNotices = { nav.navigate(NoticesRoute) { launchSingleTop = true } },
                )
            }
            composable<WorkoutRoute> { entry ->
                val id = entry.toRoute<WorkoutRoute>().id
                WorkoutScreen(
                    id,
                    onBack = { nav.popIfOn(WorkoutRoute::class) },
                    onOpenActivity = { activityId -> nav.navigate(ActivityDetailRoute(activityId)) },
                    onEdit = { nav.navigate(WorkoutEditorRoute(id = id)) },
                    onSetUpWatch = setUpWatch,
                    onStart = { nav.navigate(RecordRoute) { launchSingleTop = true } },
                )
            }
            composable<NewWorkoutRoute> { entry ->
                val date = entry.toRoute<NewWorkoutRoute>().date
                NewWorkoutScreen(
                    onBack = { nav.popIfOn(NewWorkoutRoute::class) },
                    // The choice gives way to the editor: Back from there returns to where it was opened.
                    onPick = { start ->
                        nav.navigate(WorkoutEditorRoute(date = date, start = start.name)) { popUpTo<NewWorkoutRoute> { inclusive = true } }
                    },
                )
            }
            composable<WorkoutEditorRoute> { entry ->
                val route = entry.toRoute<WorkoutEditorRoute>()
                WorkoutEditorScreen(
                    id = route.id,
                    date = route.date?.let(LocalDate::parse),
                    start = route.start?.let { name -> WorkoutStart.entries.firstOrNull { it.name == name } },
                    onBack = { nav.popIfOn(WorkoutEditorRoute::class) },
                    onSaved = { saved ->
                        if (route.id == null) {
                            // A new workout opens on its own page, and Back from there returns to the calendar.
                            nav.navigate(WorkoutRoute(saved)) { popUpTo<WorkoutEditorRoute> { inclusive = true } }
                        } else {
                            nav.popIfOn(WorkoutEditorRoute::class)
                        }
                    },
                )
            }
            composable<PlanRoute> { entry ->
                val id = entry.toRoute<PlanRoute>().id
                PlanScreen(
                    id,
                    onBack = { nav.popIfOn(PlanRoute::class) },
                    onOpenWorkout = { w -> nav.navigate(WorkoutRoute(w)) },
                    onOpenRace = { nav.navigate(RaceRoute(id)) { launchSingleTop = true } },
                    onSetUpWatch = setUpWatch,
                )
            }
            composable<RaceRoute> { entry ->
                val id = entry.toRoute<RaceRoute>().planId
                RaceScreen(
                    id,
                    onBack = { nav.popIfOn(RaceRoute::class) },
                    onOpenWorkout = { w -> nav.navigate(WorkoutRoute(w)) },
                    onOpenPlan = { nav.navigate(PlanRoute(id)) { popUpTo<RaceRoute> { inclusive = true } } },
                )
            }
            composable<PlansRoute> {
                PlansScreen(
                    onBack = { nav.popIfOn(PlansRoute::class) },
                    onOpenPlan = { id -> nav.navigate(PlanRoute(id)) },
                    onNewPlan = { nav.navigate(NewPlanRoute()) },
                    onHistory = { nav.navigate(PlanHistoryRoute) { launchSingleTop = true } },
                )
            }
            composable<PlanHistoryRoute> {
                PlanHistoryScreen(onBack = { nav.popIfOn(PlanHistoryRoute::class) }, onOpenPlan = { id -> nav.navigate(PlanRoute(id)) })
            }
            composable<NewPlanRoute> { entry ->
                val route = entry.toRoute<NewPlanRoute>()
                PlanDraftScreen(
                    goal = route.goal?.let { name -> TrainingGoal.entries.firstOrNull { it.name == name } },
                    focus = route.focus?.let { name -> PlanFocus.entries.firstOrNull { it.name == name } },
                    onBack = { nav.popIfOn(NewPlanRoute::class) },
                    // The form gives way to the draft: Back from the draft returns to where the form was opened.
                    onCreated = { id -> nav.navigate(PlanRoute(id)) { popUpTo<NewPlanRoute> { inclusive = true } } },
                )
            }
            composable<YouRoute> {
                YouScreen(
                    YouWays(
                        run = { id -> nav.navigate(ActivityDetailRoute(id)) }, runs = { nav.navigate(RunsRoute) { launchSingleTop = true } },
                        body = { nav.navigate(BodyRoute) { launchSingleTop = true } }, trophies = { nav.navigate(TrophiesRoute) { launchSingleTop = true } },
                        shoes = { nav.navigate(ShoesRoute) { launchSingleTop = true } }, week = { openWeek(lastWeek.last()) }, year = { nav.navigate(YearRoute()) { launchSingleTop = true } },
                        profile = { nav.navigate(ProfileRoute) { launchSingleTop = true } },
                        settings = openSettings, record = record,
                    ),
                )
            }
            composable<BodyRoute> { BodyScreen(onBack = { nav.popIfOn(BodyRoute::class) }) }
            composable<ShoesRoute> { ShoesScreen(onBack = { nav.popIfOn(ShoesRoute::class) }) }
            composable<StreetsRoute> { StreetsScreen(onBack = { nav.popIfOn(StreetsRoute::class) }, onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) }, onFindRoute = { openWay(null) }) }
            composable<RecordRoute> {
                // The finished run takes the page's place: Back from it goes to the tab it was opened from.
                RecordScreen(onBack = { nav.popIfOn(RecordRoute::class) }, onOpenActivity = { id -> nav.navigate(AfterRunRoute(id)) { popUpTo<RecordRoute> { inclusive = true } } })
            }
            composable<AfterRunRoute> { entry ->
                val id = entry.toRoute<AfterRunRoute>().id
                AfterRunScreen(id, onDone = { nav.popIfOn(AfterRunRoute::class) }, onOpenRun = { nav.navigate(ActivityDetailRoute(id)) }, onEdit = { nav.navigate(ActivityDetailRoute(id, edit = true)) })
            }
            composable<TerritoryRoute> { entry ->
                TerritoryScreen(
                    area = entry.toRoute<TerritoryRoute>().area, onBack = { nav.popIfOn(TerritoryRoute::class) }, onWay = openWay, onRecord = record,
                    onOpenStreet = openStreet, onOpenTown = openTown,
                )
            }
            composable<StreetRouteRoute> { entry -> StreetRouteScreen(area = entry.toRoute<StreetRouteRoute>().area, onBack = { nav.popIfOn(StreetRouteRoute::class) }, onRun = { nav.navigate(RecordRoute) { launchSingleTop = true } }) }
            composable<GymEditRoute> { entry -> GymEditScreen(entry.toRoute<GymEditRoute>().id, onBack = { nav.popIfOn(GymEditRoute::class) }) }
            composable<TrophiesRoute> { TrophiesScreen(onBack = { nav.popIfOn(TrophiesRoute::class) }, onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) }) }
            composable<YearRoute> { entry -> YearScreen(onBack = { nav.popIfOn(YearRoute::class) }, onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) }, watch = entry.toRoute<YearRoute>().watch) }
            composable<SettingsRoute> {
                SettingsScreen(
                    onBack = { nav.popIfOn(SettingsRoute::class) },
                    onOpenAccount = { nav.navigate(AccountRoute) { launchSingleTop = true } },
                    onOpenPlanHistory = { nav.navigate(PlanHistoryRoute) { launchSingleTop = true } },
                    onOpenLegal = { nav.navigate(LegalRoute) { launchSingleTop = true } },
                    onOpenPlus = { nav.navigate(PlusRoute) { launchSingleTop = true } },
                    onOpenPrivacy = openPrivacy,
                    onAddActivity = addActivity,
                    onSetUpWatch = setUpWatch,
                )
            }
            composable<ProfileRoute> {
                ProfileScreen(
                    onBack = { nav.popIfOn(ProfileRoute::class) },
                    onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) },
                    onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                    onOpenRank = openRank,
                    onOpenPlus = { nav.navigate(PlusRoute) { launchSingleTop = true } },
                    onFindPeople = findPeople,
                    onOpenPeople = { id, followers -> nav.navigate(PeopleListRoute(id, followers)) },
                    onOpenFriends = { nav.showPeople() },
                )
            }
            composable<PlusRoute> { PlusScreen(onBack = { nav.popIfOn(PlusRoute::class) }) }
            composable<RankRoute> { RankScreen(onBack = { nav.popIfOn(RankRoute::class) }, onOpenBoard = openBoard) }
            composable<LeaderboardRoute> { LeaderboardScreen(onBack = { nav.popIfOn(LeaderboardRoute::class) }, onOpenPerson = openPerson, onOpenFriends = { nav.showPeople() }) }
            composable<WeekRoute> { entry -> WeekScreen(LocalDate.parse(entry.toRoute<WeekRoute>().monday), onBack = { nav.popIfOn(WeekRoute::class) }, onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) }) }
            composable<PeopleRoute> {
                FriendsScreen(
                    onBack = { nav.popIfOn(PeopleRoute::class) }, onFindPeople = findPeople, onOpenPerson = openPerson, onOpenPrivacy = openPrivacy,
                    onOpenCrew = { nav.navigate(CrewRoute) { launchSingleTop = true } }, onOpenBoard = openBoard, onOpenRank = openRank,
                )
            }
            composable<CrewRoute> { CrewScreen(onBack = { nav.popIfOn(CrewRoute::class) }) }
            composable<NoticesRoute> {
                NoticesScreen(onBack = { nav.popIfOn(NoticesRoute::class) }, onOpenPerson = openPerson, onOpenRun = { id -> nav.navigate(ActivityDetailRoute(id)) })
            }
            composable<FindPeopleRoute> { FindPeopleScreen(onBack = { nav.popIfOn(FindPeopleRoute::class) }, onOpenPerson = openPerson) }
            composable<PersonRoute> { entry ->
                val id = entry.toRoute<PersonRoute>().id
                PersonScreen(id, onBack = { nav.popIfOn(PersonRoute::class) }, onOpenList = { nav.navigate(PeopleListRoute(id, it)) }, onRecord = { nav.navigate(RecordRoute) { launchSingleTop = true } })
            }
            composable<PeopleListRoute> { entry ->
                val r = entry.toRoute<PeopleListRoute>()
                PeopleListScreen(r.id, r.followers, onBack = { nav.popIfOn(PeopleListRoute::class) }, onOpenPerson = openPerson)
            }
            composable<PrivacyRoute> { PrivacyScreen(onBack = { nav.popIfOn(PrivacyRoute::class) }, onOpenBlocked = { nav.navigate(BlockedRoute) { launchSingleTop = true } }) }
            composable<AddActivityRoute> {
                // What was added takes the page's place.
                AddActivityScreen(onBack = { nav.popIfOn(AddActivityRoute::class) }, onAdded = { id -> nav.navigate(ActivityDetailRoute(id)) { popUpTo<AddActivityRoute> { inclusive = true } } })
            }
            composable<WatchSetupRoute> { WatchSetupScreen(onBack = { nav.popIfOn(WatchSetupRoute::class) }) }
            composable<LegalRoute> {
                LegalScreen(
                    onBack = { nav.popIfOn(LegalRoute::class) },
                    onOpenCredits = { nav.navigate(CreditsRoute) { launchSingleTop = true } },
                )
            }
            composable<BlockedRoute> { BlockedScreen(onBack = { nav.popIfOn(BlockedRoute::class) }) }
            composable<CreditsRoute> { CreditsScreen(onBack = { nav.popIfOn(CreditsRoute::class) }, onOpenSoftware = { nav.navigate(SoftwareRoute) { launchSingleTop = true } }) }
            composable<SoftwareRoute> { SoftwareScreen(onBack = { nav.popIfOn(SoftwareRoute::class) }) }
            composable<AccountRoute> { AccountScreen(onBack = { nav.popIfOn(AccountRoute::class) }) }
        }
    }

    // One tree for both, so the NavHost keeps its place when the window crosses 600 dp (rotation, split screen,
    // a foldable opening) and each screen keeps what it remembers, such as the activity chosen beside the list.
    Row(Modifier.fillMaxSize()) {
        if (wide) {
            // Tablets and landscape: navigation rail instead of a bottom bar.
            NavigationRail(containerColor = FitColors.Ground, header = { RunItem(run, onPlan, Modifier.widthIn(min = 80.dp).heightIn(min = 64.dp)) }) {
                tabs.forEach { tab ->
                    NavigationRailItem(
                        modifier = Modifier.testTag(TestTags.tab(tab.key)),
                        selected = tab == current,
                        onClick = { nav.selectTab(tab, current) },
                        icon = { TabIcon(tab, onPlan, newInFeed) },
                        label = { Text(stringResource(tab.title(onPlan))) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = FitColors.Accent,
                            selectedTextColor = FitColors.Accent,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = FitColors.Muted,
                            unselectedTextColor = FitColors.Muted,
                        ),
                    )
                }
            }
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            containerColor = FitColors.Ground,
            bottomBar = {
                Column {
                    // Clear of the phone's own bar, where the tabs aren't already.
                    if (recording) RecordingStrip(record, if (wide || !onTab) Modifier.navigationBarsPadding() else Modifier)
                    if (!wide && onTab) NavigationBar(containerColor = FitColors.Ground, tonalElevation = 0.dp) {
                        tabs.forEachIndexed { i, tab ->
                            if (i == 2) RunItem(run, onPlan, Modifier.weight(1f).heightIn(min = 80.dp))
                            NavigationBarItem(
                                modifier = Modifier.testTag(TestTags.tab(tab.key)),
                                selected = tab == current,
                                onClick = { nav.selectTab(tab, current) },
                                icon = { TabIcon(tab, onPlan, newInFeed) },
                                label = { TabLabel(stringResource(tab.title(onPlan)), onPlan) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = FitColors.Accent,
                                    selectedTextColor = FitColors.Accent,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = FitColors.Muted,
                                    unselectedTextColor = FitColors.Muted,
                                ),
                            )
                        }
                    }
                }
            },
            // Pages run under the status bar, where their maps are, and clear the phone's bar at the bottom themselves.
            contentWindowInsets = if (wide) WindowInsets.systemBars.only(WindowInsetsSides.End) else WindowInsets(0),
        ) { padding ->
            // Shrink the page when the keyboard is up so the focused field scrolls into view;
            // consumeWindowInsets stops the bottom bar height from being counted twice.
            content(Modifier.padding(padding).consumeWindowInsets(padding).imePadding())
        }
    }
}

/** Friends' runs not seen yet are counted on Feed. */
@Composable
private fun TabIcon(tab: Tab, onPlan: Boolean, new: Int) {
    if (tab == Tab.FEED && new > 0) {
        val words = pluralStringResource(Res.plurals.feed_new, new, new)
        BadgedBox({ Badge(Modifier.testTag(TestTags.FEED_NEW).clearAndSetSemantics { contentDescription = words }, containerColor = FitColors.Accent, contentColor = FitColors.OnAccent) { Text("$new") } }) { Icon(if (tab == Tab.PLAN && !onPlan) FitIcons.Home else tab.icon, contentDescription = null) }
    } else {
        Icon(if (tab == Tab.PLAN && !onPlan) FitIcons.Home else tab.icon, contentDescription = null)
    }
}

/** The way to a run, between the tabs and over their line. */
@Composable
private fun RunItem(onClick: () -> Unit, onPlan: Boolean, modifier: Modifier = Modifier) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.testTag(TestTags.RECORD).clickable(press, indication = null, role = Role.Button, onClick = onClick).sinksWhenPressed(press).padding(top = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(FitIcons.RunSign, null, tint = FitColors.Accent)
        Box(Modifier.padding(top = 3.dp)) { TabLabel(stringResource(Res.string.record_run), onPlan) }
    }
}

/**
 * A bottom-bar label in Material's style, made smaller when the longest of them wouldn't fit a tab (a narrow phone,
 * or large text), so none loses its end. Every tab is as wide as the others, so all come out the same size.
 */
@Composable
private fun TabLabel(title: String, onPlan: Boolean) {
    val base = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val titles = Tab.entries.map { stringResource(it.title(onPlan)) } + stringResource(Res.string.record_run)
    BoxWithConstraints {
        val room = constraints.maxWidth.toFloat()
        val widest = remember(base, measurer, titles) {
            titles.maxOf { measurer.measure(it, base, softWrap = false).size.width }.toFloat()
        }
        val scale = if (widest <= room) 1f else room / widest
        val style = if (scale == 1f) base else base.copy(fontSize = base.fontSize * scale, letterSpacing = base.letterSpacing * scale)
        Text(title, maxLines = 1, softWrap = false, style = style)
    }
}

/** Pops only while [route] is on top, so a double tap on Back can't also close the screen below. */
private fun NavHostController.popIfOn(route: KClass<*>) {
    if (currentDestination?.hasRoute(route) == true) popBackStack()
}

/** Switches tabs keeping each tab's back stack; tapping the current tab again returns to its first screen. */
private fun NavHostController.selectTab(tab: Tab, current: Tab) {
    if (tab == current) {
        popBackStack(tab.route, inclusive = false)
        return
    }
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** You and your friends, over the page you are on. */
private fun NavHostController.showPeople() = navigate(PeopleRoute) { launchSingleTop = true }
