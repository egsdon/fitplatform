package io.fitplatform.shared.trophies

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.poppingIn
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.rank.WonAwards
import io.fitplatform.shared.rank.WonAwardsViewModel
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.trophies_count
import io.fitplatform.shared.resources.trophies_earned
import io.fitplatform.shared.resources.trophies_line
import io.fitplatform.shared.resources.trophies_new_label
import io.fitplatform.shared.resources.trophies_title
import io.fitplatform.shared.resources.trophies_to_get
import io.fitplatform.shared.resources.trophy_with
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Every trophy: those earned, newest first, then those still to get, nearest first. Each opens a sheet about it. */
@Composable
fun TrophiesScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit) {
    val vm = koinViewModel<TrophiesViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val won by koinViewModel<WonAwardsViewModel>().won.collectAsStateWithLifecycle()
    val title = stringResource(Res.string.trophies_title)
    val earnedTitle = stringResource(Res.string.trophies_earned)
    val toGetTitle = stringResource(Res.string.trophies_to_get)
    val thisYear = remember { ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).year }

    var open by remember { mutableStateOf<Trophy?>(null) }

    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 132.dp) {
                SkyTitle(title, style = MaterialTheme.typography.headlineLarge)
                s.trophies?.let { all ->
                    RollingText(stringResource(Res.string.trophies_count, all.count { it.earned }, all.size), Modifier.padding(top = 6.dp).testTag(TestTags.TROPHIES_COUNT), style = MaterialTheme.typography.displaySmall)
                }
                SkyLineText(stringResource(Res.string.trophies_line))
            }
        },
        bar = { BackButton(onBack) },
    ) {
        val all = s.trophies
        if (all == null) {
            loadingPart()
            return@FitPage
        }
        val earned = all.filter { it.earned }.sortedByDescending { it.on }
        val toGet = all.filter { !it.earned }.sortedByDescending { it.share }
        grid("earned", earnedTitle, earned, s, thisYear) { open = it }
        if (won.isNotEmpty()) part(key = "won", top = 28.dp) { WonAwards(won, s.units, thisYear) }
        grid("to-get", toGetTitle, toGet, s, thisYear) { open = it }
    }
    open?.let { TrophySheet(it, s.units, onOpenActivity) { open = null } }
}

private fun LazyListScope.grid(key: String, title: String, trophies: List<Trophy>, s: TrophiesState, thisYear: Int, onOpen: (Trophy) -> Unit) {
    if (trophies.isEmpty()) return
    part(key = "$key-title", top = 28.dp) { SectionTitle(title) }
    trophies.chunked(COLUMNS).forEachIndexed { row, three ->
        part(key = "$key-$row", top = if (row == 0) 4.dp else 20.dp, like = "trophy-row") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                three.forEachIndexed { i, t -> Cell(t, s.units, thisYear, t.kind in s.fresh, i, Modifier.weight(1f), onOpen) }
                repeat(COLUMNS - three.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Cell(t: Trophy, units: UnitSystem, thisYear: Int, fresh: Boolean, order: Int, modifier: Modifier, onOpen: (Trophy) -> Unit) {
    val name = TrophyWords.title(t.kind, units).resolve()
    val under = TrophyWords.under(t, units, thisYear).resolve()
    val description = stringResource(Res.string.trophy_with, name, under)
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { onOpen(t) }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
            }
            .testTag(TestTags.trophy(t.kind.name)).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TrophyBadge(t, Modifier.poppingIn(order))
        // Room for "New" over each, so the names line up.
        Text(
            if (fresh) stringResource(Res.string.trophies_new_label) else "", Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.labelSmall, color = FitColors.Accent, maxLines = 1,
        )
        Text(name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(under, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, color = FitColors.Muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val COLUMNS = 3
