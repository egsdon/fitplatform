package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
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
import io.fitplatform.shared.HomeViewModel
import io.fitplatform.shared.ui.TabPage
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

@Composable
fun HomeScreen(onOpenProfile: () -> Unit) {
    val vm = koinViewModel<HomeViewModel>()
    val profile by vm.profile.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    TabPage(title = greeting(profile), subtitle = todayLabel(profile)) {
        SectionHeader("Today")
        FitCard {
            Text("Nothing scheduled", style = MaterialTheme.typography.titleMedium)
            Text(
                "Workouts from your training plan will show up here. Plans come with the Coach in an upcoming update.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionHeader("Your numbers")
        FitCard {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                StatTile(profile?.maxHr?.toString() ?: "—", "MAX HR" + sourceSuffix(profile?.maxHrSource), unit = "bpm")
                StatTile(profile?.restingHr?.toString() ?: "—", "RESTING HR" + sourceSuffix(profile?.restingHrSource), unit = "bpm")
            }
            if (profile?.maxHr == null || profile?.restingHr == null) {
                TextButton(onClick = onOpenProfile, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("Add your heart-rate values in Profile")
                }
            }
        }

        SectionHeader("Devices")
        FitCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(FitIcons.Watch, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text("Garmin", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Not connected. Automatic activity sync is coming in an upcoming update.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        profile?.let { Text(unitsLine(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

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
