package io.fitplatform.shared.rank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.rank.Challenge
import io.fitplatform.contracts.rank.ChallengeKind
import io.fitplatform.contracts.rank.Challenges
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.shared.Hours
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.challenge_days
import io.fitplatform.shared.resources.challenge_done
import io.fitplatform.shared.resources.challenge_early
import io.fitplatform.shared.resources.challenge_late
import io.fitplatform.shared.resources.challenge_long
import io.fitplatform.shared.resources.challenge_minutes
import io.fitplatform.shared.resources.challenge_points
import io.fitplatform.shared.resources.challenge_so_far
import io.fitplatform.shared.resources.challenge_weekend
import io.fitplatform.shared.resources.challenges_title
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import org.jetbrains.compose.resources.stringResource

internal object ChallengeWords {
    fun title(c: Challenge): UiText = when (c.kind) {
        ChallengeKind.DAYS -> uiText(Res.string.challenge_days, c.goal)
        ChallengeKind.MINUTES -> uiText(Res.string.challenge_minutes, c.goal)
        ChallengeKind.LONG -> uiText(Res.string.challenge_long, c.goal)
        ChallengeKind.EARLY -> uiText(Res.string.challenge_early, Hours.full(Challenges.EARLY))
        ChallengeKind.WEEKEND -> uiText(Res.string.challenge_weekend)
        ChallengeKind.LATE -> uiText(Res.string.challenge_late, Hours.full(Challenges.LATE))
    }
}

/** This week's challenges, each with how far along it is and what it adds to the rank. */
@Composable
internal fun ChallengesPart(all: List<Challenge>) {
    SectionTitle(stringResource(Res.string.challenges_title))
    RowsCard(
        all.map { c ->
            @Composable {
                val done = c.doneOn != null
                val title = ChallengeWords.title(c).resolve()
                val points = stringResource(Res.string.challenge_points, Challenges.POINTS)
                val state = if (done) stringResource(Res.string.challenge_done, points) else if (c.goal > 1) stringResource(Res.string.challenge_so_far, c.done, c.goal) else points
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics(mergeDescendants = true) { contentDescription = "$title, $state" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = if (done) FitColors.Muted else FitColors.White)
                        if (!done && c.goal > 1) FitBar(c.done.toFloat() / c.goal, Modifier.padding(top = 10.dp), height = 6.dp)
                    }
                    if (done) Icon(FitIcons.Check, null, Modifier.size(20.dp), tint = FitColors.Accent)
                    Text(points, style = MaterialTheme.typography.titleMedium, color = if (done) FitColors.Accent else FitColors.Muted)
                }
            }
        },
        Modifier.testTag(TestTags.CHALLENGES),
    )
}
