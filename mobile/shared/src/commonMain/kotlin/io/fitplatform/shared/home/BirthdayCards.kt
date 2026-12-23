package io.fitplatform.shared.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.poppingIn
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.birthday_friend
import io.fitplatform.shared.resources.birthday_from
import io.fitplatform.shared.resources.birthday_happy
import io.fitplatform.shared.resources.birthday_own
import io.fitplatform.shared.resources.birthday_sent
import io.fitplatform.shared.resources.birthday_wish
import io.fitplatform.shared.trophies.burst
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** Your own birthday, with who wished you a happy one. */
@Composable
internal fun BirthdayCard(name: String, wishes: List<String>, modifier: Modifier = Modifier) {
    FitCard(modifier.testTag(TestTags.HOME_BIRTHDAY)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cake(Modifier.burst(60.dp).poppingIn(0))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.birthday_happy, name.substringBefore(' ')), style = MaterialTheme.typography.titleLarge)
                Text(
                    if (wishes.isEmpty()) stringResource(Res.string.birthday_own) else stringResource(Res.string.birthday_from, wishes.joinToString(", ")),
                    style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
                )
            }
        }
    }
}

/** A friend's, until midnight where they are. */
@Composable
internal fun FriendBirthdayCard(friend: FriendDto, busy: Boolean, modifier: Modifier = Modifier, onWish: () -> Unit) {
    FitCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cake(Modifier.poppingIn(0))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.birthday_friend, friend.name), style = MaterialTheme.typography.titleLarge)
                if (friend.wished) Text(stringResource(Res.string.birthday_sent), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            }
        }
        if (!friend.wished) {
            FitSecondaryButton(
                stringResource(Res.string.birthday_wish), onWish, Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.BIRTHDAY_WISH),
                enabled = !busy, container = FitColors.Lifted,
            )
        }
    }
}

/** A cake with three candles. */
@Composable
private fun Cake(modifier: Modifier = Modifier) = Spacer(
    modifier.size(56.dp).drawBehind {
        val u = size.width / 56
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) =
            drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))
        for (x in listOf(16f, 28f, 40f)) {
            box(x - 1.5f, 14f, 3f, 12f, 1f, FitColors.White)
            drawOval(FitColors.Done, Offset((x - 2.5f) * u, 5f * u), Size(5f * u, 8f * u))
        }
        box(8f, 24f, 40f, 24f, 5f, FitColors.Accent)
        // The icing, running down.
        box(8f, 24f, 40f, 9f, 4.5f, FitColors.White)
        for (x in listOf(14f, 27f, 38f)) box(x, 28f, 6f, 10f, 3f, FitColors.White)
        box(3f, 48f, 50f, 3f, 1.5f, FitColors.Muted)
    },
)
