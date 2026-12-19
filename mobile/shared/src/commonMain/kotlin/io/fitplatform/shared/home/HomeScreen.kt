package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.designsystem.StatTile
import io.fitplatform.domain.Profile
import io.fitplatform.shared.calendar.ActivityRow
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WeekVolume
import io.fitplatform.shared.calendar.WorkoutCard
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.greeting_afternoon
import io.fitplatform.shared.resources.greeting_evening
import io.fitplatform.shared.resources.greeting_hello
import io.fitplatform.shared.resources.greeting_morning
import io.fitplatform.shared.resources.home_add_hr
import io.fitplatform.shared.resources.home_devices
import io.fitplatform.shared.resources.home_garmin_connected
import io.fitplatform.shared.resources.home_garmin_not_connected
import io.fitplatform.shared.resources.home_garmin_open
import io.fitplatform.shared.resources.home_garmin_reconnect
import io.fitplatform.shared.resources.home_max_hr
import io.fitplatform.shared.resources.home_next
import io.fitplatform.shared.resources.home_no_plan_text
import io.fitplatform.shared.resources.home_no_plan_title
import io.fitplatform.shared.resources.home_nothing_today_text
import io.fitplatform.shared.resources.home_nothing_today_title
import io.fitplatform.shared.resources.home_offline
import io.fitplatform.shared.resources.home_open_calendar
import io.fitplatform.shared.resources.home_rest_day_text
import io.fitplatform.shared.resources.home_rest_day_title
import io.fitplatform.shared.resources.home_resting_hr
import io.fitplatform.shared.resources.home_this_week
import io.fitplatform.shared.resources.home_today
import io.fitplatform.shared.resources.home_units_imperial
import io.fitplatform.shared.resources.home_units_metric
import io.fitplatform.shared.resources.home_your_numbers
import io.fitplatform.shared.resources.source_entered
import io.fitplatform.shared.resources.source_estimated
import io.fitplatform.shared.resources.source_measured
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.value_with_source
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
/** Home: today's training, this week's, your heart-rate numbers and your devices. */
fun HomeScreen(
    onOpenProfile: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
) {
    val vm = koinViewModel<HomeViewModel>()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    TabPage(title = greeting(profile), subtitle = todayLabel(profile)) {
        if (s.loaded) {
            Today(s, onOpenCalendar, onOpenWorkout, onOpenActivity)
            s.week?.takeIf { s.currentPlan != null || it.days.any { d -> d.workouts.isNotEmpty() || d.activities.isNotEmpty() } }?.let { week ->
                SectionHeader(stringResource(Res.string.home_this_week))
                WeekVolume(week, s.units, Modifier.testTag(TestTags.HOME_WEEK))
            }
            if (s.offline) Text(stringResource(Res.string.home_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionHeader(stringResource(Res.string.home_your_numbers))
        FitCard {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                val bpm = stringResource(Res.string.unit_bpm)
                StatTile(profile?.maxHr?.toString() ?: "—", withSource(Res.string.home_max_hr, profile?.maxHrSource), unit = bpm)
                StatTile(profile?.restingHr?.toString() ?: "—", withSource(Res.string.home_resting_hr, profile?.restingHrSource), unit = bpm)
            }
            if (profile?.maxHr == null || profile?.restingHr == null) {
                TextButton(onClick = onOpenProfile, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(Res.string.home_add_hr))
                }
            }
        }

        SectionHeader(stringResource(Res.string.home_devices))
        FitCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(FitIcons.Watch, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Garmin", style = MaterialTheme.typography.titleMedium)  // a name: the same in every language
                    Text(
                        stringResource(garminLine(s.garmin)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Connecting is on Profile, once the server has Garmin set up.
            if (s.garmin?.configured == true) {
                TextButton(onClick = onOpenProfile, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(Res.string.home_garmin_open))
                }
            }
        }
        profile?.let { Text(unitsLine(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Today's workouts and runs, or what today is when there are none. */
@Composable
private fun ColumnScope.Today(s: HomeState, onOpenCalendar: () -> Unit, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit) {
    val day = s.todayDay
    val workouts = day?.workouts.orEmpty()
    val matched = workouts.mapNotNull { it.completedActivityId }.toSet()
    val runs = day?.activities.orEmpty().filter { it.id !in matched }
    SectionHeader(stringResource(Res.string.home_today))
    if (workouts.isEmpty() && runs.isEmpty()) {
        FitCard(Modifier.testTag(TestTags.HOME_TODAY)) {
            val (title, text) = when {
                s.currentPlan == null -> Res.string.home_no_plan_title to Res.string.home_no_plan_text
                day?.restDay == true -> Res.string.home_rest_day_title to Res.string.home_rest_day_text
                else -> Res.string.home_nothing_today_title to Res.string.home_nothing_today_text
            }
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.next?.let { Note(stringResource(Res.string.home_next, TrainingFormat.date(it.scheduledOn).resolve(), it.definition.name)) }
            if (s.currentPlan == null) {
                TextButton(onClick = onOpenCalendar, contentPadding = PaddingValues(0.dp)) { Text(stringResource(Res.string.home_open_calendar)) }
            }
        }
        return
    }
    Column(Modifier.testTag(TestTags.HOME_TODAY), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        workouts.forEach { w -> WorkoutCard(w, s.today, s.units) { onOpenWorkout(w.id) } }
        runs.forEach { a -> ActivityRow(a, s.units) { onOpenActivity(a.id) } }
        s.next?.let { Note(stringResource(Res.string.home_next, TrainingFormat.date(it.scheduledOn).resolve(), it.definition.name)) }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun greeting(p: Profile?): String {
    val name = p?.displayName?.substringBefore(' ') ?: return stringResource(Res.string.greeting_hello)
    val hour = Clock.System.now().toLocalDateTime(zoneOf(p)).hour
    val greeting = when (hour) {
        in 5..11 -> Res.string.greeting_morning
        in 12..17 -> Res.string.greeting_afternoon
        else -> Res.string.greeting_evening
    }
    return stringResource(greeting, name)
}

private fun todayLabel(p: Profile?): String {
    val d = Clock.System.now().toLocalDateTime(zoneOf(p)).date
    val day = d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
    val month = d.month.name.lowercase().replaceFirstChar { it.uppercase() }
    return "$day, ${d.day} $month"
}

private fun zoneOf(p: Profile?) = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()

/** A value's label, and where the value came from when that is known: "MAX HR · MEASURED". */
@Composable
private fun withSource(label: StringResource, source: ValueSource?): String {
    val text = stringResource(label)
    val from = when (source) {
        ValueSource.MEASURED -> Res.string.source_measured
        ValueSource.CALCULATED -> Res.string.source_estimated
        ValueSource.USER_ENTERED -> Res.string.source_entered
        null -> return text
    }
    return stringResource(Res.string.value_with_source, text, stringResource(from))
}

@Composable
private fun unitsLine(p: Profile) = stringResource(
    if (p.unitSystem == UnitSystem.METRIC) Res.string.home_units_metric else Res.string.home_units_imperial,
    p.timezone,
)

private fun garminLine(garmin: IntegrationDto?): StringResource = when (garmin?.status) {
    IntegrationStatus.CONNECTED -> Res.string.home_garmin_connected
    IntegrationStatus.NEEDS_REAUTH, IntegrationStatus.REVOKED_BY_USER -> Res.string.home_garmin_reconnect
    IntegrationStatus.NOT_CONNECTED, null -> Res.string.home_garmin_not_connected
}
