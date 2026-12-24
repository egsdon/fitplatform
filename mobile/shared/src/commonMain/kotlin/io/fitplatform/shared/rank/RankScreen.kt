package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.rank.Season
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitBarChart
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.poppingIn
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.board_title
import io.fitplatform.shared.resources.range_to
import io.fitplatform.shared.resources.rank_bronze
import io.fitplatform.shared.resources.rank_diamond
import io.fitplatform.shared.resources.rank_drops
import io.fitplatform.shared.resources.rank_gold
import io.fitplatform.shared.resources.rank_ladder
import io.fitplatform.shared.resources.rank_legend
import io.fitplatform.shared.resources.rank_new
import io.fitplatform.shared.resources.rank_none
import io.fitplatform.shared.resources.rank_platinum
import io.fitplatform.shared.resources.rank_points
import io.fitplatform.shared.resources.rank_points_label
import io.fitplatform.shared.resources.rank_rule
import io.fitplatform.shared.resources.rank_silver
import io.fitplatform.shared.resources.rank_to_next
import io.fitplatform.shared.resources.rank_today
import io.fitplatform.shared.resources.rank_week
import io.fitplatform.shared.resources.rank_weeks
import io.fitplatform.shared.resources.season_ends
import io.fitplatform.shared.resources.season_past
import io.fitplatform.shared.trophies.burst
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

class RankViewModel(private val book: RankBook, activities: ActivityRepository) : ViewModel() {
    val best: StateFlow<BestEver?> = BestEver.observe(activities).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until worked out. */
    val now: StateFlow<RankNow?> = book.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun seen(now: RankNow) = book.see(now)
}

internal object RankWords {
    fun tier(tier: RankTier): UiText = uiText(
        when (tier) {
            RankTier.BRONZE -> Res.string.rank_bronze
            RankTier.SILVER -> Res.string.rank_silver
            RankTier.GOLD -> Res.string.rank_gold
            RankTier.PLATINUM -> Res.string.rank_platinum
            RankTier.DIAMOND -> Res.string.rank_diamond
            RankTier.LEGEND -> Res.string.rank_legend
        },
    )

    /** "Jul to Sep", with the year when it isn't [thisYear]. */
    fun season(s: Season, thisYear: Int?): UiText {
        val months = uiText(Res.string.range_to, Dates.shortMonth(s.start.month), Dates.shortMonth(s.last.month))
        return if (s.start.year == thisYear) months else listOf(months, UiText.Plain("${s.start.year}")).joinedBy(" ")
    }

    /** "Gold II". */
    fun name(rank: Rank?): UiText {
        if (rank == null) return uiText(Res.string.rank_none)
        return listOfNotNull(tier(rank.tier), rank.division?.let { UiText.Plain("I".repeat(it)) }).joinedBy(" ")
    }
}

/** The rank, what is missing to the next, how it went, and the whole ladder. */
@Composable
fun RankScreen(onBack: () -> Unit, onOpenBoard: () -> Unit, onOpenSeason: (LocalDate) -> Unit) {
    val vm = koinViewModel<RankViewModel>()
    val now by vm.now.collectAsStateWithLifecycle()
    var ladder by remember { mutableStateOf(false) }
    var seasons by remember { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(now) { now?.let(vm::seen) }
    val name = RankWords.name(now?.rank).resolve()
    val rule = stringResource(Res.string.rank_rule, RankMath.DAYS)
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 132.dp) {
                now?.let {
                    RankBadge(it.rank?.tier, it.rank?.division, Modifier.poppingIn(0), size = 96.dp)
                    SkyTitle(name, style = MaterialTheme.typography.displaySmall)
                    SkyLineText(pluralStringResource(Res.plurals.rank_points, it.points, RecoveryFormat.grouped(it.points)))
                }
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val r = now
        if (r == null) {
            loadingPart()
            return@FitPage
        }
        part(key = "next") {
            Column(Modifier.testTag(TestTags.RANK_NEXT)) {
                r.next?.let { next ->
                    val left = next.from - r.points
                    Text(pluralStringResource(Res.plurals.rank_to_next, left, left, RankWords.name(next).resolve()), style = MaterialTheme.typography.titleLarge)
                    FitBar(r.share, Modifier.padding(top = 12.dp), color = next.tier.color())
                }
                r.dropsOn?.takeIf { !r.dropsWithSeason }?.let { Text(stringResource(Res.string.rank_drops, Dates.dayMonth(it).resolve()), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted) }
                Text(rule, Modifier.padding(top = if (r.dropsOn == null || r.dropsWithSeason) 12.dp else 0.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                r.season?.let { Text(stringResource(Res.string.season_ends, Dates.dayMonth(it.last).resolve()), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted) }
            }
        }
        part(key = "board", top = 24.dp) { FitPrimaryButton(stringResource(Res.string.board_title), onOpenBoard, Modifier.fillMaxWidth().testTag(TestTags.OPEN_BOARD)) }
        part(key = "challenges", top = 30.dp) { ChallengesPart(r.challenges) }
        part(key = "weeks", top = 30.dp) {
            val at = (picked ?: r.weeks.lastIndex).coerceIn(r.weeks.indices)
            SectionTitle(stringResource(Res.string.rank_weeks, RankMath.WEEKS))
            FitBarChart(
                values = r.weeks.map { it.points.toDouble() },
                selected = at,
                onSelect = { picked = it },
                barDescription = { i -> weekLine(r.weeks[i], i == r.weeks.lastIndex) },
                valueLabel = { RecoveryFormat.grouped(it.roundToInt()) },
                xLabels = listOf(0, r.weeks.lastIndex / 2).associateWith { Dates.dayMonth(r.weeks[it].on).resolve() } + (r.weeks.lastIndex to stringResource(Res.string.rank_today)),
            )
            Text(weekLine(r.weeks[at], at == r.weeks.lastIndex), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        part(key = "more", top = 26.dp) {
            RowsCard(
                listOfNotNull(
                    if (r.past.isEmpty()) null else ({ FitRow(stringResource(Res.string.season_past), Modifier.testTag(TestTags.SEASONS), value = "${r.past.size}", onClick = { seasons = true }) }),
                    { FitRow(stringResource(Res.string.rank_ladder), Modifier.testTag(TestTags.LADDER), onClick = { ladder = true }) },
                ),
            )
        }
    }
    val r = now ?: return
    if (seasons) FitSheet(stringResource(Res.string.season_past), onDismiss = { seasons = false }) { sheet ->
            RowsCard(
                r.past.map { p ->
                    @Composable {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            RankBadge(p.rank.tier, p.rank.division, size = 34.dp)
                            FitRow(RankWords.name(p.rank).resolve(), Modifier.weight(1f), value = RankWords.season(p.season, r.season?.start?.year).resolve(), onClick = { sheet.close(); onOpenSeason(p.season.start) })
                        }
                    }
                },
            )
    }
    if (ladder) FitSheet(stringResource(Res.string.rank_ladder), onDismiss = { ladder = false }, subtitle = stringResource(Res.string.rank_points_label)) {
            RowsCard(
                RankTier.entries.reversed().map { tier ->
                    @Composable {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            RankBadge(tier, null, size = 34.dp)
                            FitRow(
                                RankWords.tier(tier).resolve(), Modifier.weight(1f),
                                value = RecoveryFormat.grouped(RankMath.LADDER.first { it.tier == tier }.from), titleColor = if (tier == r.rank?.tier) FitColors.Accent else FitColors.White,
                            )
                        }
                    }
                },
            )
    }
}

/** "4 Dec: Gold II, 552 points". */
@Composable
private fun weekLine(w: RankWeek, today: Boolean): String = stringResource(
    Res.string.rank_week, if (today) stringResource(Res.string.rank_today) else Dates.dayMonth(w.on).resolve(),
    RankWords.name(w.rank).resolve(), pluralStringResource(Res.plurals.rank_points, w.points, RecoveryFormat.grouped(w.points)),
)

/** The rank with the way to the next; on Home only after a climb, with [fresh] over it. */
@Composable
internal fun RankCard(r: RankNow, onClick: () -> Unit, modifier: Modifier = Modifier, fresh: Boolean = false) {
    FitCard(modifier.testTag(if (fresh) TestTags.HOME_RANK else TestTags.OPEN_RANK), onClick = onClick, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RankBadge(r.rank?.tier, r.rank?.division, if (fresh) Modifier.burst(64.dp).poppingIn(0) else Modifier, size = 64.dp)
            Column(Modifier.weight(1f)) {
                if (fresh) Text(stringResource(Res.string.rank_new), style = MaterialTheme.typography.labelLarge, color = FitColors.Muted)
                Text(RankWords.name(r.rank).resolve(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                val next = r.next
                if (next != null) {
                    val left = next.from - r.points
                    Text(pluralStringResource(Res.plurals.rank_to_next, left, left, RankWords.name(next).resolve()), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                    if (!fresh) FitBar(r.share, Modifier.padding(top = 10.dp), color = next.tier.color(), height = 6.dp)
                } else {
                    Text(pluralStringResource(Res.plurals.rank_points, r.points, RecoveryFormat.grouped(r.points)), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                }
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}
