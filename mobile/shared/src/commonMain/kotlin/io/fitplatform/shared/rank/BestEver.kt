package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.rank.Challenges
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.best_longest
import io.fitplatform.shared.resources.best_title
import io.fitplatform.shared.resources.best_total
import io.fitplatform.shared.resources.best_week
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The most there ever was, of all runs. */
data class BestEver(val longestM: Double, val longestId: String, val longestOn: LocalDate, val weekM: Double, /** Its Monday. */ val week: LocalDate, val totalM: Double) {
    companion object {
        /** Null without a run that has a distance. */
        fun of(runs: List<ActivitySummary>, zone: TimeZone): BestEver? {
            val far = runs.filter { it.sport == Sport.RUNNING && (it.distanceM ?: 0.0) > 0 }.sortedBy { it.startAt }
            fun day(a: ActivitySummary) = ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date
            val longest = far.maxByOrNull { it.distanceM!! } ?: return null
            val week = far.groupBy { Challenges.monday(day(it)) }.mapValues { (_, w) -> w.sumOf { it.distanceM!! } }.maxBy { it.value }
            return BestEver(longest.distanceM!!, longest.id, day(longest), week.value, week.key, far.sumOf { it.distanceM!! })
        }

        fun observe(activities: ActivityRepository): Flow<BestEver?> =
            activities.observe(Sport.RUNNING).map { of(it, TimeZone.currentSystemDefault()) }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }
}

@Composable
internal fun BestEverPart(best: BestEver, rank: SeasonRank?, units: UnitSystem, onOpenRank: () -> Unit, onOpenActivity: (String) -> Unit) {
    val thisYear = ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).year
    SectionTitle(stringResource(Res.string.best_title))
    RowsCard(
        listOfNotNull(
            rank?.let { r ->
                @Composable {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RankBadge(r.rank.tier, r.rank.division, size = 34.dp)
                        FitRow(RankWords.name(r.rank).resolve(), Modifier.weight(1f), value = RankWords.season(r.season, thisYear).resolve(), onClick = onOpenRank)
                    }
                }
            },
            { FitRow(stringResource(Res.string.best_longest), remark = Dates.date(best.longestOn, thisYear).resolve(), value = ActivityFormat.distanceShort(best.longestM, units).resolve(), onClick = { onOpenActivity(best.longestId) }) },
            { FitRow(stringResource(Res.string.best_week), remark = Dates.date(best.week, thisYear).resolve(), value = ActivityFormat.distanceShort(best.weekM, units).resolve()) },
            { FitRow(stringResource(Res.string.best_total), value = ActivityFormat.distanceShort(best.totalM, units).resolve()) },
        ),
        Modifier.testTag(TestTags.BEST_EVER),
    )
}
