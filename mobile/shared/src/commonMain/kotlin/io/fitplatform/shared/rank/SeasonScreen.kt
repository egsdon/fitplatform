package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.friends.SeasonAwardDto
import io.fitplatform.contracts.api.friends.SeasonRunnerDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.rank.Season
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.poppingIn
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.friends.rememberTextSharer
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.award_title
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.season_congrats
import io.fitplatform.shared.resources.season_finished_as
import io.fitplatform.shared.resources.season_finished_in
import io.fitplatform.shared.resources.season_friends
import io.fitplatform.shared.resources.season_new
import io.fitplatform.shared.resources.season_share
import io.fitplatform.shared.resources.share_button
import io.fitplatform.shared.resources.then_distance
import io.fitplatform.shared.resources.then_runs
import io.fitplatform.shared.resources.then_time
import io.fitplatform.shared.trophies.burst
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

class SeasonViewModel(start: LocalDate, private val book: SeasonBook, profiles: ProfileRepository, games: FriendGamesRepository) : ViewModel() {
    val season = Season(start)

    /** The one that ended last: friends' places are known for it, and it is worth congratulating for. */
    val latest = season == book.last()
    val over: StateFlow<SeasonOver?> = book.observe(season).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val profile: StateFlow<Profile?> = profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _friends = MutableStateFlow<List<SeasonRunnerDto>>(emptyList())
    val friends: StateFlow<List<SeasonRunnerDto>> = _friends.asStateFlow()
    private val _awards = MutableStateFlow<List<SeasonAwardDto>>(emptyList())
    val awards: StateFlow<List<SeasonAwardDto>> = _awards.asStateFlow()

    init {
        // Without a connection the page is only your own season.
        if (latest) viewModelScope.launch { (games.season() as? Outcome.Success)?.value?.let {
            if (it.start == start) {
                _friends.value = it.runners
                _awards.value = it.awards
            }
        } }
    }

    fun seen() = book.see(season)
}

/** The end of a season: the rank it came to, what was run, and who of your friends finished where. */
@Composable
fun SeasonScreen(start: LocalDate, onBack: () -> Unit) {
    val vm = koinViewModel<SeasonViewModel>(key = "$start") { parametersOf(start) }
    val over by vm.over.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val friends by vm.friends.collectAsStateWithLifecycle()
    val awards by vm.awards.collectAsStateWithLifecycle()
    val units = profile?.unitSystem ?: UnitSystem.METRIC
    val share = rememberTextSharer()
    LaunchedEffect(Unit) { vm.seen() }
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 132.dp) {
                over?.let { o ->
                    val rank = RankWords.name(o.rank).resolve()
                    RankBadge(o.rank.tier, o.rank.division, Modifier.burst(112.dp).poppingIn(0), size = 112.dp)
                    if (vm.latest) {
                        SkyTitle(stringResource(Res.string.season_congrats, profile?.displayName.orEmpty().substringBefore(' ')))
                        SkyLineText(stringResource(Res.string.season_finished_in, RankWords.season(o.season, o.season.start.year).resolve(), rank))
                    } else {
                        SkyTitle(rank, RankWords.season(o.season, null).resolve())
                    }
                }
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val o = over
        if (o == null) {
            loadingPart()
            return@FitPage
        }
        part(key = "numbers") {
            FitCard {
                StatGrid(
                    listOf(
                        StatValue(YearFormat.distance(o.meters, units).resolve(), stringResource(Res.string.then_distance)),
                        StatValue("${o.runs}", stringResource(Res.string.then_runs)),
                        StatValue(YearFormat.hours(o.seconds).resolve(), stringResource(Res.string.then_time)),
                    ),
                )
            }
        }
        if (friends.size > 1) part(key = "friends", top = 26.dp) {
            SectionTitle(stringResource(Res.string.season_friends))
            RowsCard(
                friends.map { f ->
                    @Composable {
                        val rank = RankMath.at(f.points)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${1 + friends.count { it.points > f.points }}", Modifier.widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
                            RankBadge(rank?.tier, rank?.division, size = 34.dp)
                            FitRow(f.name, Modifier.weight(1f), remark = RankWords.name(rank).resolve(), value = RecoveryFormat.grouped(f.points), titleColor = if (f.you) FitColors.Accent else FitColors.White)
                        }
                    }
                },
            )
        }
        if (awards.isNotEmpty()) part(key = "awards", top = 26.dp) {
            SectionTitle(stringResource(Res.string.award_title))
            AwardRows(awards, units)
        }
        part(key = "share", top = 26.dp) {
            val text = stringResource(
                Res.string.season_share, RankWords.name(o.rank).resolve(), YearFormat.distance(o.meters, units).resolve(),
                pluralStringResource(Res.plurals.runs_count, o.runs, o.runs),
            )
            FitPrimaryButton(stringResource(Res.string.share_button), { share(text) }, Modifier.fillMaxWidth().testTag(TestTags.SEASON_SHARE))
            if (vm.latest) SmallNote(stringResource(Res.string.season_new), Modifier.padding(top = 10.dp))
        }
    }
}

/** On Home, in the first weeks of the next season until it was opened. */
@Composable
internal fun SeasonCard(o: SeasonOver, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FitCard(modifier.testTag(TestTags.HOME_SEASON), onClick = onClick, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RankBadge(o.rank.tier, o.rank.division, Modifier.burst(64.dp).poppingIn(0), size = 64.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.season_finished_as), style = MaterialTheme.typography.labelLarge, color = FitColors.Muted)
                Text(RankWords.name(o.rank).resolve(), style = MaterialTheme.typography.titleLarge)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}
