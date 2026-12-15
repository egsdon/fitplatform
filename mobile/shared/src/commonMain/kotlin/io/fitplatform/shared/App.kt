package io.fitplatform.shared

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitTheme
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.ThemeMode
import io.fitplatform.shared.auth.LoginScreen
import io.fitplatform.shared.auth.RegisterScreen
import io.fitplatform.shared.home.HomeScreen
import io.fitplatform.shared.activities.ActivitiesPanes
import io.fitplatform.shared.activities.ActivityDetailScreen
import io.fitplatform.shared.calendar.CalendarScreen
import io.fitplatform.shared.coach.CoachScreen
import io.fitplatform.shared.calendar.PlanDraftScreen
import io.fitplatform.shared.calendar.PlanScreen
import io.fitplatform.shared.calendar.PlansScreen
import io.fitplatform.shared.calendar.WorkoutEditorScreen
import io.fitplatform.shared.calendar.WorkoutScreen
import io.fitplatform.shared.progress.ProgressScreen
import io.fitplatform.shared.profile.ProfileScreen
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.resources.tab_calendar
import io.fitplatform.shared.resources.tab_coach
import io.fitplatform.shared.resources.tab_home
import io.fitplatform.shared.resources.tab_profile
import io.fitplatform.shared.resources.tab_progress
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import kotlin.reflect.KClass

@Serializable data object LoginRoute
@Serializable data object RegisterRoute
@Serializable data object HomeRoute
@Serializable data object ActivitiesRoute
@Serializable data class ActivityDetailRoute(val id: String)
@Serializable data object CalendarRoute
@Serializable data class WorkoutRoute(val id: String)

/** A new workout on [date] (ISO), or the planned workout [id]'s steps. */
@Serializable data class WorkoutEditorRoute(val id: String? = null, val date: String? = null)
@Serializable data class PlanRoute(val id: String)
@Serializable data object PlansRoute
@Serializable data object NewPlanRoute
@Serializable data object CoachRoute
@Serializable data object ProgressRoute
@Serializable data object ProfileRoute

/** A tab: [title] is what it says, in the reader's language; [key] names it for the UI tests, in any language. */
private enum class Tab(val route: Any, val routeClass: KClass<*>, val key: String, val title: StringResource, val icon: ImageVector) {
    HOME(HomeRoute, HomeRoute::class, "Home", Res.string.tab_home, FitIcons.Home),
    ACTIVITIES(ActivitiesRoute, ActivitiesRoute::class, "Activities", Res.string.tab_activities, FitIcons.Activity),
    CALENDAR(CalendarRoute, CalendarRoute::class, "Calendar", Res.string.tab_calendar, FitIcons.Calendar),
    COACH(CoachRoute, CoachRoute::class, "Coach", Res.string.tab_coach, FitIcons.Coach),
    PROGRESS(ProgressRoute, ProgressRoute::class, "Progress", Res.string.tab_progress, FitIcons.Progress),
    PROFILE(ProfileRoute, ProfileRoute::class, "Profile", Res.string.tab_profile, FitIcons.Profile),
}

/** Root composable shared by Android and iOS. */
@Composable
fun App() {
    val vm = koinViewModel<AppViewModel>()
    val session by vm.session.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    SystemBarsEffect(darkTheme = dark)
    FitTheme(darkTheme = dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (session) {
                SessionState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                SessionState.SignedOut -> AuthFlow()
                is SessionState.SignedIn -> MainShell()
            }
        }
    }
}

@Composable
private fun AuthFlow() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = LoginRoute) {
        composable<LoginRoute> { LoginScreen(onCreateAccount = { nav.navigate(RegisterRoute) }) }
        composable<RegisterRoute> { RegisterScreen(onBackToLogin = { nav.popBackStack() }) }
    }
}

@Composable
private fun MainShell() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStack.collectAsStateWithLifecycle()
    // The tab of the nearest tab screen in the back stack: a run opened from the calendar keeps Calendar selected.
    val current = backStack.lastOrNull { e -> Tab.entries.any { e.destination.hasRoute(it.routeClass) } }
        ?.let { e -> Tab.entries.first { e.destination.hasRoute(it.routeClass) } }
        ?: Tab.HOME

    BoxWithConstraints(Modifier.fillMaxSize()) {
        MainShellLayout(nav, current, wide = maxWidth >= 600.dp)
    }
}

@Composable
private fun MainShellLayout(nav: NavHostController, current: Tab, wide: Boolean) {
    val content: @Composable (Modifier) -> Unit = { modifier ->
        NavHost(nav, startDestination = HomeRoute, modifier = modifier) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpenProfile = { nav.selectTab(Tab.PROFILE, current = Tab.HOME) },
                    onOpenCalendar = { nav.selectTab(Tab.CALENDAR, current = Tab.HOME) },
                    onOpenWorkout = { id -> nav.navigate(WorkoutRoute(id)) },
                    onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) },
                )
            }
            composable<ActivitiesRoute> { ActivitiesPanes(onOpen = { id -> nav.navigate(ActivityDetailRoute(id)) }) }
            composable<ActivityDetailRoute> { entry ->
                ActivityDetailScreen(entry.toRoute<ActivityDetailRoute>().id, onBack = { nav.popIfOn(ActivityDetailRoute::class) })
            }
            composable<CalendarRoute> {
                CalendarScreen(
                    onOpenWorkout = { id -> nav.navigate(WorkoutRoute(id)) },
                    onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) },
                    onOpenPlan = { id -> nav.navigate(PlanRoute(id)) },
                    onNewPlan = { nav.navigate(NewPlanRoute) },
                    onAllPlans = { nav.navigate(PlansRoute) },
                    onNewWorkout = { date -> nav.navigate(WorkoutEditorRoute(date = date.toString())) },
                )
            }
            composable<WorkoutRoute> { entry ->
                val id = entry.toRoute<WorkoutRoute>().id
                WorkoutScreen(
                    id,
                    onBack = { nav.popIfOn(WorkoutRoute::class) },
                    onOpenActivity = { activityId -> nav.navigate(ActivityDetailRoute(activityId)) },
                    onEdit = { nav.navigate(WorkoutEditorRoute(id = id)) },
                )
            }
            composable<WorkoutEditorRoute> { entry ->
                val route = entry.toRoute<WorkoutEditorRoute>()
                WorkoutEditorScreen(
                    id = route.id,
                    date = route.date?.let(LocalDate::parse),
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
                PlanScreen(
                    entry.toRoute<PlanRoute>().id,
                    onBack = { nav.popIfOn(PlanRoute::class) },
                    onOpenWorkout = { id -> nav.navigate(WorkoutRoute(id)) },
                )
            }
            composable<PlansRoute> {
                PlansScreen(
                    onBack = { nav.popIfOn(PlansRoute::class) },
                    onOpenPlan = { id -> nav.navigate(PlanRoute(id)) },
                    onNewPlan = { nav.navigate(NewPlanRoute) },
                )
            }
            composable<NewPlanRoute> {
                PlanDraftScreen(
                    onBack = { nav.popIfOn(NewPlanRoute::class) },
                    // The form gives way to the draft: Back from the draft returns to where the form was opened.
                    onCreated = { id -> nav.navigate(PlanRoute(id)) { popUpTo<NewPlanRoute> { inclusive = true } } },
                )
            }
            composable<CoachRoute> { CoachScreen() }
            composable<ProgressRoute> { ProgressScreen(onOpenActivity = { id -> nav.navigate(ActivityDetailRoute(id)) }) }
            composable<ProfileRoute> { ProfileScreen() }
        }
    }

    // One tree for both, so the NavHost keeps its place when the window crosses 600 dp (rotation, split screen,
    // a foldable opening) and each screen keeps what it remembers, such as the activity chosen beside the list.
    Row(Modifier.fillMaxSize()) {
        if (wide) {
            // Tablets and landscape: navigation rail instead of a bottom bar.
            NavigationRail {
                Tab.entries.forEach { tab ->
                    NavigationRailItem(
                        modifier = Modifier.testTag(TestTags.tab(tab.key)),
                        selected = tab == current,
                        onClick = { nav.selectTab(tab, current) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.title)) },
                    )
                }
            }
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            bottomBar = {
                if (!wide) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Tab.entries.forEach { tab ->
                            NavigationBarItem(
                                modifier = Modifier.testTag(TestTags.tab(tab.key)),
                                selected = tab == current,
                                onClick = { nav.selectTab(tab, current) },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { TabLabel(tab) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            },
            // Beside the rail, which takes the start side, the page stays clear of the system bars, so a list's last item
            // can scroll out from under a 3-button navigation bar.
            contentWindowInsets = if (wide) {
                WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
            } else {
                ScaffoldDefaults.contentWindowInsets
            },
        ) { padding ->
            // Shrink the page when the keyboard is up so the focused field scrolls into view;
            // consumeWindowInsets stops the bottom bar height from being counted twice.
            content(Modifier.padding(padding).consumeWindowInsets(padding).imePadding())
        }
    }
}

/**
 * A bottom-bar label in Material's style, made smaller when the longest of the six wouldn't fit a tab (a narrow phone,
 * or large text), so none loses its end. Every tab is as wide as the others, so all six come out the same size.
 */
@Composable
private fun TabLabel(tab: Tab) {
    val base = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val titles = Tab.entries.map { stringResource(it.title) }
    BoxWithConstraints {
        val room = constraints.maxWidth.toFloat()
        val widest = remember(base, measurer, titles) {
            titles.maxOf { measurer.measure(it, base, softWrap = false).size.width }.toFloat()
        }
        val scale = if (widest <= room) 1f else room / widest
        val style = if (scale == 1f) base else base.copy(fontSize = base.fontSize * scale, letterSpacing = base.letterSpacing * scale)
        Text(titles[tab.ordinal], maxLines = 1, softWrap = false, style = style)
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
