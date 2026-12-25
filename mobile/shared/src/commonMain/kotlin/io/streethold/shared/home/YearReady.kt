package io.streethold.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitCard
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.domain.ActivitySummary
import io.streethold.domain.ReminderSettings
import io.streethold.shared.film.YearFilm
import io.streethold.shared.progress.YearFormat
import io.streethold.shared.progress.YearMath
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.runs_count
import io.streethold.shared.resources.year_ready
import io.streethold.shared.resources.year_ready_line
import io.streethold.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The year whose video is ready to watch, and what it came to. */
data class YearReady(val year: Int, val meters: Double, val runs: Int) {
    companion object {
        /** The year ending or just over, from 28 December to 10 January; null for the rest of the year. */
        fun yearFor(today: LocalDate): Int? = when {
            today.month.number == 12 && today.day >= 28 -> today.year
            today.month.number == 1 && today.day <= 10 -> today.year - 1
            else -> null
        }

        /** Null too when that year has too few runs for a video. */
        fun of(runs: List<ActivitySummary>, zone: TimeZone, today: LocalDate): YearReady? {
            val running = YearMath.running(runs, yearFor(today) ?: return null, zone, today) ?: return null
            val film = YearFilm.of(runs, running, 0, zone, today) ?: return null
            return YearReady(film.year, running.meters, running.runs)
        }
    }
}

/** Which year's video was opened from Home: its card doesn't come back. */
class YearSeen(private val settings: ReminderSettings) {
    private val _year = MutableStateFlow(settings.yearSeen())
    val year: StateFlow<Int?> = _year.asStateFlow()

    fun see(year: Int?) {
        _year.value = year
        settings.seeYear(year)
    }
}

/** "Your 2026 is ready": opens the year with its video playing. */
@Composable
internal fun YearReadyCard(y: YearReady, units: UnitSystem, onClick: () -> Unit) {
    FitCard(Modifier.testTag(TestTags.HOME_YEAR), onClick = onClick, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.year_ready, y.year.toString()), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(Res.string.year_ready_line, YearFormat.distance(y.meters, units).resolve(), pluralStringResource(Res.plurals.runs_count, y.runs, y.runs)),
                    style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
                )
            }
            Icon(FitIcons.Play, null, Modifier.size(32.dp), tint = FitColors.Accent)
        }
    }
}
