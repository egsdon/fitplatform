package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.TabPage
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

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
                SectionHeader("This week")
                WeekVolume(week, s.units, Modifier.testTag(TestTags.HOME_WEEK))
            }
            if (s.offline) Text(OFFLINE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionHeader("Your numbers")
        FitCard {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                StatTile(profile?.maxHr?.toString() ?: "—", "MAX HR" + sourceSuffix(profile?.maxHrSource), unit = "bpm")
                StatTile(profile?.restingHr?.toString() ?: "—", "RESTING HR" + sourceSuffix(profile?.restingHrSource), unit = "bpm")
            }
            if (profile?.maxHr == null || profile?.restingHr == null) {
                TextButton(onClick = onOpenProfile, contentPadding = PaddingValues(0.dp)) {
                    Text("Add your heart-rate values in Profile")
                }
            }
        }

        SectionHeader("Devices")
        FitCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(FitIcons.Watch, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Garmin", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Not connected yet: syncing needs Garmin's approval of this app. Until then, import your watch's .FIT files in Activities.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
    SectionHeader("Today")
    if (workouts.isEmpty() && runs.isEmpty()) {
        FitCard(Modifier.testTag(TestTags.HOME_TODAY)) {
            val (title, text) = when {
                s.currentPlan == null -> "No plan yet" to "Make a training plan in Calendar, or add a workout to any day."
                day?.restDay == true -> "Rest day" to "Nothing planned today: recovery is part of the plan."
                else -> "Nothing planned today" to "Your plan has nothing on today."
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.next?.let { Note("Next: ${TrainingFormat.date(it.scheduledOn)}, ${it.definition.name}") }
            if (s.currentPlan == null) {
                TextButton(onClick = onOpenCalendar, contentPadding = PaddingValues(0.dp)) { Text("Open Calendar") }
            }
        }
        return
    }
    Column(Modifier.testTag(TestTags.HOME_TODAY), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        workouts.forEach { w -> WorkoutCard(w, s.today, s.units) { onOpenWorkout(w.id) } }
        runs.forEach { a -> ActivityRow(a, s.units) { onOpenActivity(a.id) } }
        s.next?.let { Note("Next: ${TrainingFormat.date(it.scheduledOn)}, ${it.definition.name}") }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

private const val OFFLINE = "Offline: today and this week as last saved on this device."

private fun greeting(p: Profile?): String {
    val name = p?.displayName?.substringBefore(' ') ?: return "Hello"
    val hour = Clock.System.now().toLocalDateTime(zoneOf(p)).hour
    val part = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    return "$part, $name"
}

private fun todayLabel(p: Profile?): String {
    val d = Clock.System.now().toLocalDateTime(zoneOf(p)).date
    val day = d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
    val month = d.month.name.lowercase().replaceFirstChar { it.uppercase() }
    return "$day, ${d.day} $month"
}

private fun zoneOf(p: Profile?) = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()

private fun sourceSuffix(source: ValueSource?) = when (source) {
    ValueSource.MEASURED -> " · MEASURED"
    ValueSource.CALCULATED -> " · ESTIMATED"
    ValueSource.USER_ENTERED -> " · ENTERED"
    null -> ""
}

private fun unitsLine(p: Profile) =
    "Units: ${if (p.unitSystem == UnitSystem.METRIC) "metric (km)" else "imperial (mi)"} · Time zone: ${p.timezone}"
