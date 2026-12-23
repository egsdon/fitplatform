package io.fitplatform.shared.rank

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.friends.SeasonAward
import io.fitplatform.contracts.api.friends.SeasonAwardDto
import io.fitplatform.contracts.api.friends.WonAwardDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.rank.Season
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.award_champion
import io.fitplatform.shared.resources.award_climb
import io.fitplatform.shared.resources.award_climb_value
import io.fitplatform.shared.resources.award_distance
import io.fitplatform.shared.resources.award_distance_value
import io.fitplatform.shared.resources.award_early
import io.fitplatform.shared.resources.award_early_value
import io.fitplatform.shared.resources.award_longest
import io.fitplatform.shared.resources.award_longest_value
import io.fitplatform.shared.resources.award_runs
import io.fitplatform.shared.resources.award_won
import io.fitplatform.shared.resources.award_you
import io.fitplatform.shared.resources.rank_points
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal object AwardWords {
    fun title(a: SeasonAward): StringResource = when (a) {
        SeasonAward.CHAMPION -> Res.string.award_champion
        SeasonAward.DISTANCE -> Res.string.award_distance
        SeasonAward.RUNS -> Res.string.award_runs
        SeasonAward.LONGEST -> Res.string.award_longest
        SeasonAward.CLIMB -> Res.string.award_climb
        SeasonAward.EARLY -> Res.string.award_early
    }

    fun icon(a: SeasonAward): ImageVector = when (a) {
        SeasonAward.CHAMPION -> FitIcons.Medal
        SeasonAward.DISTANCE -> FitIcons.Activity
        SeasonAward.RUNS -> FitIcons.Calendar
        SeasonAward.LONGEST -> FitIcons.Straight
        SeasonAward.CLIMB -> FitIcons.Mountain
        SeasonAward.EARLY -> FitIcons.Sun
    }

    /** What it was won with: "1,204 points", "312 km in all". */
    @Composable
    fun value(a: SeasonAward, value: Double, units: UnitSystem): String {
        val n = value.toInt()
        return when (a) {
            SeasonAward.CHAMPION -> pluralStringResource(Res.plurals.rank_points, n, RecoveryFormat.grouped(n))
            SeasonAward.DISTANCE -> stringResource(Res.string.award_distance_value, YearFormat.distance(value, units).resolve())
            SeasonAward.RUNS -> pluralStringResource(Res.plurals.runs_count, n, n)
            SeasonAward.LONGEST -> stringResource(Res.string.award_longest_value, ActivityFormat.distanceRound(value, units)?.resolve().orEmpty())
            SeasonAward.CLIMB -> stringResource(Res.string.award_climb_value, ActivityFormat.elevation(value, units)?.resolve().orEmpty())
            SeasonAward.EARLY -> pluralStringResource(Res.plurals.award_early_value, n, n)
        }
    }
}

/** Who among friends won what. */
@Composable
internal fun AwardRows(awards: List<SeasonAwardDto>, units: UnitSystem) = RowsCard(
    awards.map { a ->
        @Composable {
            FitRow(
                stringResource(AwardWords.title(a.award)), remark = AwardWords.value(a.award, a.value, units), value = if (a.you) stringResource(Res.string.award_you) else a.name,
                icon = AwardWords.icon(a.award), titleColor = if (a.you) FitColors.Accent else FitColors.White,
            )
        }
    },
    Modifier.testTag(TestTags.SEASON_AWARDS),
)

/** What you won in earlier seasons; without a connection the trophies page is whole without it. */
class WonAwardsViewModel(games: FriendGamesRepository) : ViewModel() {
    private val _won = MutableStateFlow<List<WonAwardDto>>(emptyList())
    val won: StateFlow<List<WonAwardDto>> = _won.asStateFlow()

    init {
        viewModelScope.launch { (games.awards() as? Outcome.Success)?.let { _won.value = it.value.awards } }
    }
}

@Composable
internal fun WonAwards(won: List<WonAwardDto>, units: UnitSystem, thisYear: Int) {
    SectionTitle(stringResource(Res.string.award_won))
    RowsCard(
        won.map { a ->
            @Composable {
                FitRow(
                    stringResource(AwardWords.title(a.award)), remark = AwardWords.value(a.award, a.value, units), value = RankWords.season(Season(a.season), thisYear).resolve(), icon = AwardWords.icon(a.award),
                )
            }
        },
    )
}
