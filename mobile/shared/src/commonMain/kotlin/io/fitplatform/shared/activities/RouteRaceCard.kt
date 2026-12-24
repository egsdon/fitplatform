package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.friends.ReplayDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.eyes.EyesDialog
import io.fitplatform.shared.film.FilmDialog
import io.fitplatform.shared.film.rememberDuelScene
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.replay_faster
import io.fitplatform.shared.resources.replay_slower
import io.fitplatform.shared.resources.replay_title
import io.fitplatform.shared.resources.route_best
import io.fitplatform.shared.resources.route_faster
import io.fitplatform.shared.resources.route_first
import io.fitplatform.shared.resources.route_gap
import io.fitplatform.shared.resources.route_last
import io.fitplatform.shared.resources.route_last_time
import io.fitplatform.shared.resources.route_race
import io.fitplatform.shared.resources.route_race_against
import io.fitplatform.shared.resources.route_same_time
import io.fitplatform.shared.resources.route_seconds
import io.fitplatform.shared.resources.route_slower
import io.fitplatform.shared.resources.route_the_best
import io.fitplatform.shared.resources.route_this_run
import io.fitplatform.shared.resources.route_title
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.territory_you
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
    fun date(day: LocalDate, thisYear: Int): UiText = Dates.dayMonthIn(day, thisYear)
}

/**
 * The run's place among every run on its route: how it went against last time, then the fastest few (and this one).
 * Another run opens on tap.
 */
@Composable
internal fun RouteRaceSection(r: RouteRace, zone: TimeZone, thisYear: Int, onOpen: (String) -> Unit, onRace: (() -> Unit)?) {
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
    if (onRace != null) FitSecondaryButton(stringResource(Res.string.route_race), onRace, Modifier.fillMaxWidth().padding(top = 12.dp).testTag(TestTags.ROUTE_RACE))
}

/** Friends who ran a part of the same way, and who was faster on it: each opens as two dots on one map. */
@Composable
internal fun ReplaySection(replays: List<ReplayDto>, units: UnitSystem, onReplay: (ReplayDto) -> Unit) {
    SectionTitle(stringResource(Res.string.replay_title))
    RowsCard(replays.map { r ->
        {
            val ahead = r.theirs.seconds.last() - r.yours.seconds.last()
            FitRow(
                r.name, Modifier.testTag(TestTags.REPLAY), value = ActivityFormat.distanceShort(r.meters.toDouble(), units).resolve(), onClick = { onReplay(r) },
                remark = when {
                    ahead > 0 -> stringResource(Res.string.replay_faster, RaceWords.gap(ahead.toDouble()).resolve())
                    ahead < 0 -> stringResource(Res.string.replay_slower, RaceWords.gap(-ahead.toDouble()).resolve())
                    else -> stringResource(Res.string.route_same_time)
                },
            )
        }
    })
}

/** Which of the other runs on the route to race: the fastest first. */
@Composable
internal fun RaceAgainstSheet(r: RouteRace, zone: TimeZone, thisYear: Int, onPick: (ActivitySummary) -> Unit, onDismiss: () -> Unit) {
    FitSheet(stringResource(Res.string.route_race_against), onDismiss) {
        r.runs.filter { it.id != r.run.id }.take(MOST_RIVALS).forEachIndexed { i, a ->
            if (i > 0) RowLine()
            FitRow(
                RaceWords.date(day(a, zone), thisYear).resolve(), Modifier.testTag(TestTags.raceAgainst(a.id)),
                remark = when (a.id) {
                    r.runs.first().id -> stringResource(Res.string.route_the_best)
                    r.last?.id -> stringResource(Res.string.route_last_time)
                    else -> null
                },
                value = ActivityFormat.duration(SameRoute.time(a)), onClick = { onPick(a) },
            )
        }
    }
}

/** The race of this run against [state]'s, once it is loaded; before that, or when it can't be, a sheet says so. */
@Composable
internal fun DuelDialog(state: DuelState, run: ActivitySummary, units: UnitSystem, zone: TimeZone, thisYear: Int, onClose: () -> Unit, /** See `Features`. */ firstPerson: Boolean = false) {
    val duel = state.duel
    val other = state.friend ?: state.other?.let { RaceWords.date(day(it, zone), thisYear).resolve() }.orEmpty()
    if (duel != null) {
        val mine = if (state.friend != null) stringResource(Res.string.territory_you) else RaceWords.date(day(run, zone), thisYear).resolve()
        // Made to be shared: without where the runs start and end.
        val shown = remember(duel) { duel.withoutEnds() }
        var eyes by remember(duel) { mutableStateOf(false) }
        if (eyes) EyesDialog(duel.mine, units, onClose = { eyes = false }, friend = duel.other, name = other)
        else FilmDialog(rememberDuelScene(shown, mine, other, units), "race-${day(run, zone)}", onEyes = if (firstPerson && run.sport == Sport.RUNNING) ({ eyes = true }) else null, onClose)
        return
    }
    FitSheet(stringResource(if (state.friend != null) Res.string.replay_title else Res.string.route_race), onClose, subtitle = state.error?.resolve() ?: other) {
        if (state.error == null) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FitColors.White) }
    }
}

private fun day(a: ActivitySummary, zone: TimeZone): LocalDate =
    ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date

private const val SHOWN = 5
private const val MOST_RIVALS = 12
