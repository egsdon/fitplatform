package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.route_best
import io.fitplatform.shared.resources.route_faster
import io.fitplatform.shared.resources.route_first
import io.fitplatform.shared.resources.route_gap
import io.fitplatform.shared.resources.route_last
import io.fitplatform.shared.resources.route_same_time
import io.fitplatform.shared.resources.route_seconds
import io.fitplatform.shared.resources.route_slower
import io.fitplatform.shared.resources.route_the_best
import io.fitplatform.shared.resources.route_this_run
import io.fitplatform.shared.resources.route_title
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

/** Words for a run among the others on its route. */
object RaceWords {
    /** "Your best on this route", "41 s faster than last time", or for the first run there, so. */
    fun headline(r: RouteRace): UiText {
        if (r.place == 0) return uiText(Res.string.route_best)
        val since = r.sinceLast ?: return uiText(Res.string.route_first)
        return when {
            abs(since) < 0.5 -> uiText(Res.string.route_same_time)
            since < 0 -> uiText(Res.string.route_faster, gap(-since))
            else -> uiText(Res.string.route_slower, gap(since))
        }
    }

    /** "41 s" under a minute, else "1:05". */
    fun gap(seconds: Double): UiText {
        val s = seconds.roundToInt()
        return if (s < 60) uiText(Res.string.route_seconds, s) else UiText.Plain(ActivityFormat.duration(s.toDouble())!!)
    }

    /** "12 Apr", with the year when not [thisYear]. */
    fun date(day: LocalDate, thisYear: Int): UiText = if (day.year == thisYear) Dates.dayMonth(day) else Dates.dayMonthYear(day)
}

/**
 * The run's place among every run on its route: how it went against last time, then the fastest few (and this one).
 * Another run opens on tap.
 */
@Composable
internal fun RouteRaceSection(r: RouteRace, zone: TimeZone, thisYear: Int, onOpen: (String) -> Unit) {
    SectionTitle(stringResource(Res.string.route_title), remark = pluralStringResource(Res.plurals.runs_count, r.runs.size, r.runs.size))
    Text(RaceWords.headline(r).resolve(), Modifier.testTag(TestTags.ROUTE_HEADLINE), style = MaterialTheme.typography.titleMedium)
    r.last?.let { last ->
        Text(
            stringResource(Res.string.route_last, RaceWords.date(day(last, zone), thisYear).resolve(), ActivityFormat.duration(SameRoute.time(last)).orEmpty()),
            style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted,
        )
    }
    val shown = r.runs.take(SHOWN).let { top -> if (r.run in top) top else top.dropLast(1) + r.run }
    RowsCard(
        shown.map { a ->
            {
                val mine = a.id == r.run.id
                val behind = r.behindBest(a)
                FitRow(
                    if (mine) stringResource(Res.string.route_this_run) else RaceWords.date(day(a, zone), thisYear).resolve(),
                    Modifier.testTag(TestTags.routeRun(a.id)),
                    remark = if (behind < 0.5) stringResource(Res.string.route_the_best) else stringResource(Res.string.route_gap, RaceWords.gap(behind).resolve()),
                    value = ActivityFormat.duration(SameRoute.time(a)),
                    onClick = if (mine) null else ({ onOpen(a.id) }),
                    titleColor = if (mine) FitColors.Accent else Color.Unspecified,
                    // Where the others have an arrow: the times line up.
                    trailing = if (mine) ({ Spacer(Modifier.width(20.dp)) }) else null,
                )
            }
        },
        Modifier.padding(top = 14.dp),
    )
}

private fun day(a: ActivitySummary, zone: TimeZone): LocalDate =
    ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date

private const val SHOWN = 5
