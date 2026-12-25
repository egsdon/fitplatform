package io.streethold.shared.trophies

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitCard
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.poppingIn
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.new_trophies
import io.streethold.shared.resources.trophy_new
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** On Today: the newest trophy not seen yet, and how many there are; it leads to all of them. */
@Composable
internal fun NewTrophyCard(trophies: List<Trophy>, units: UnitSystem, onClick: () -> Unit) {
    val newest = trophies.firstOrNull() ?: return
    FitCard(Modifier.testTag(TestTags.HOME_TROPHY), onClick = onClick, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TrophyBadge(newest, Modifier.burst(BADGE).poppingIn(0), size = BADGE)
            Column(Modifier.weight(1f)) {
                Text(
                    if (trophies.size == 1) stringResource(Res.string.trophy_new) else pluralStringResource(Res.plurals.new_trophies, trophies.size, trophies.size),
                    style = MaterialTheme.typography.labelLarge, color = FitColors.Muted, maxLines = 1,
                )
                Text(TrophyWords.title(newest.kind, units).resolve(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(TrophyWords.text(newest.kind, units).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

private val BADGE = 64.dp
