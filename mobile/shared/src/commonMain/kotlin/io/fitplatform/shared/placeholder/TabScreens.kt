package io.fitplatform.shared.placeholder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.shared.HomeViewModel
import io.fitplatform.shared.ui.TabPage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

// These tabs have no data source yet. Their empty states say what will appear and when,
// rather than showing invented numbers.

@Composable
fun ActivitiesScreen() = TabPage(title = "Activities") {
    EmptyState(
        icon = FitIcons.Activity,
        title = "No activities yet",
        message = "Your runs, rides and swims will appear here with maps, splits and charts. " +
            "FIT file import and automatic Garmin sync arrive in upcoming updates.",
    )
}

@Composable
fun CoachScreen() = TabPage(title = "Coach") {
    EmptyState(
        icon = FitIcons.Coach,
        title = "Your coach is on the way",
        message = "The AI coach builds training plans from your real history: volume, paces, heart rate " +
            "and races. It needs activity data first, so it arrives after activity import.",
    )
}

@Composable
fun ProgressScreen() = TabPage(title = "Progress") {
    EmptyState(
        icon = FitIcons.Progress,
        title = "No progress data yet",
        message = "Weekly volume, pace and heart-rate trends, personal records and race predictions " +
            "appear here once you have activities.",
    )
}

/** Shows the real current week in the user's time zone, with their preferred rest days marked. */
@Composable
fun CalendarScreen() {
    val vm = koinViewModel<HomeViewModel>()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val zone = profile?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(zone).date
    val monday = today.minus(DatePeriod(days = today.dayOfWeek.isoDayNumber - 1))
    val restDays = profile?.preferredRestDays.orEmpty()

    TabPage(title = "Calendar", subtitle = "This week") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0 until 7).forEach { offset ->
                val day = monday.plus(DatePeriod(days = offset))
                DayCell(day, isToday = day == today, isRest = day.dayOfWeek.isoDayNumber in restDays, Modifier.weight(1f))
            }
        }
        EmptyState(
            icon = FitIcons.Calendar,
            title = "No workouts scheduled",
            message = "Scheduled workouts, completed activities and weekly volume will fill this calendar. " +
                "Rest days come from your profile.",
        )
    }
}

@Composable
private fun DayCell(day: LocalDate, isToday: Boolean, isRest: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .background(if (isToday) colors.primary else colors.surfaceContainer, shape)
            .border(1.dp, if (isToday) colors.primary else colors.outlineVariant, shape)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val fg = if (isToday) colors.onPrimary else colors.onSurface
        Text(day.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f))
        Text(day.day.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg)
        Text(if (isRest) "Rest" else " ", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
    }
}
