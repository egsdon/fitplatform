package io.fitplatform.shared

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitTheme
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.ThemeMode
import io.fitplatform.shared.auth.LoginScreen
import io.fitplatform.shared.auth.RegisterScreen
import io.fitplatform.shared.home.HomeScreen
import io.fitplatform.shared.activities.ActivitiesScreen
import io.fitplatform.shared.activities.ActivityDetailScreen
import io.fitplatform.shared.placeholder.CalendarScreen
import io.fitplatform.shared.placeholder.CoachScreen
import io.fitplatform.shared.placeholder.ProgressScreen
import io.fitplatform.shared.profile.ProfileScreen
import io.fitplatform.shared.ui.TestTags
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import kotlin.reflect.KClass

@Serializable data object LoginRoute
@Serializable data object RegisterRoute
@Serializable data object HomeRoute
@Serializable data object ActivitiesRoute
@Serializable data class ActivityDetailRoute(val id: String)
@Serializable data object CalendarRoute
@Serializable data object CoachRoute
@Serializable data object ProgressRoute
@Serializable data object ProfileRoute

private enum class Tab(val route: Any, val routeClass: KClass<*>, val label: String, val icon: ImageVector) {
    HOME(HomeRoute, HomeRoute::class, "Home", FitIcons.Home),
    ACTIVITIES(ActivitiesRoute, ActivitiesRoute::class, "Activities", FitIcons.Activity),
    CALENDAR(CalendarRoute, CalendarRoute::class, "Calendar", FitIcons.Calendar),
    COACH(CoachRoute, CoachRoute::class, "Coach", FitIcons.Coach),
    PROGRESS(ProgressRoute, ProgressRoute::class, "Progress", FitIcons.Progress),
    PROFILE(ProfileRoute, ProfileRoute::class, "Profile", FitIcons.Profile),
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
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val current = when {
        destination?.hasRoute(ActivityDetailRoute::class) == true -> Tab.ACTIVITIES
        else -> Tab.entries.firstOrNull { tab -> destination?.hasRoute(tab.routeClass) == true } ?: Tab.HOME
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        MainShellLayout(nav, current, wide = maxWidth >= 600.dp)
    }
}

@Composable
private fun MainShellLayout(nav: NavHostController, current: Tab, wide: Boolean) {
    val content: @Composable (Modifier) -> Unit = { modifier ->
        NavHost(nav, startDestination = HomeRoute, modifier = modifier) {
            composable<HomeRoute> { HomeScreen(onOpenProfile = { nav.selectTab(Tab.PROFILE, current = Tab.HOME) }) }
            composable<ActivitiesRoute> { ActivitiesScreen(onOpen = { id -> nav.navigate(ActivityDetailRoute(id)) }) }
            composable<ActivityDetailRoute> { entry ->
                // Only pop while this screen is on top, so a double tap on Back can't also close the list.
                ActivityDetailScreen(entry.toRoute<ActivityDetailRoute>().id, onBack = {
                    if (nav.currentDestination?.hasRoute(ActivityDetailRoute::class) == true) nav.popBackStack()
                })
            }
            composable<CalendarRoute> { CalendarScreen() }
            composable<CoachRoute> { CoachScreen() }
            composable<ProgressRoute> { ProgressScreen() }
            composable<ProfileRoute> { ProfileScreen() }
        }
    }

    if (wide) {
        // Tablets and landscape: navigation rail instead of a bottom bar.
        Row(Modifier.fillMaxSize()) {
            NavigationRail {
                Tab.entries.forEach { tab ->
                    NavigationRailItem(
                        modifier = Modifier.testTag(TestTags.tab(tab.label)),
                        selected = tab == current,
                        onClick = { nav.selectTab(tab, current) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
            content(Modifier.fillMaxSize().imePadding())
        }
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            modifier = Modifier.testTag(TestTags.tab(tab.label)),
                            selected = tab == current,
                            onClick = { nav.selectTab(tab, current) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = {
                                Text(tab.label, maxLines = 1, overflow = TextOverflow.Clip, style = MaterialTheme.typography.labelSmall)
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            // Shrink the page when the keyboard is up so the focused field scrolls into view;
            // consumeWindowInsets stops the bottom bar height from being counted twice.
            content(Modifier.padding(padding).consumeWindowInsets(padding).imePadding())
        }
    }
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
