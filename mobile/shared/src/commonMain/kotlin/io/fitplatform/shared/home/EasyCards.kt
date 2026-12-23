package io.fitplatform.shared.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.easy_backwards
import io.fitplatform.shared.resources.easy_card
import io.fitplatform.shared.resources.easy_card_rest
import io.fitplatform.shared.resources.easy_card_turn
import io.fitplatform.shared.resources.easy_dogs
import io.fitplatform.shared.resources.easy_hello
import io.fitplatform.shared.resources.easy_hill
import io.fitplatform.shared.resources.easy_new_street
import io.fitplatform.shared.resources.easy_no_pace
import io.fitplatform.shared.resources.easy_nose
import io.fitplatform.shared.resources.easy_orange
import io.fitplatform.shared.resources.easy_quiet
import io.fitplatform.shared.resources.easy_slower
import io.fitplatform.shared.resources.easy_talk
import io.fitplatform.shared.resources.easy_view
import io.fitplatform.shared.resources.rest_bed
import io.fitplatform.shared.resources.rest_call
import io.fitplatform.shared.resources.rest_legs_up
import io.fitplatform.shared.resources.rest_shoes
import io.fitplatform.shared.resources.rest_stretch
import io.fitplatform.shared.resources.rest_walk
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A small thing to do on an easy run, or on a day of rest. Nothing is counted or asked about afterwards. */
enum class EasyCard(val rest: Boolean, val text: StringResource, val icon: ImageVector) {
    TALK(false, Res.string.easy_talk, FitIcons.Heart),
    ORANGE(false, Res.string.easy_orange, FitIcons.Camera),
    QUIET(false, Res.string.easy_quiet, FitIcons.Wave),
    NEW_STREET(false, Res.string.easy_new_street, FitIcons.TurnRight),
    HELLO(false, Res.string.easy_hello, FitIcons.Profile),
    NO_PACE(false, Res.string.easy_no_pace, FitIcons.Watch),
    VIEW(false, Res.string.easy_view, FitIcons.Mountain),
    DOGS(false, Res.string.easy_dogs, FitIcons.Plus),
    SLOWER(false, Res.string.easy_slower, FitIcons.ChevronDown),
    NOSE(false, Res.string.easy_nose, FitIcons.Wave),
    BACKWARDS(false, Res.string.easy_backwards, FitIcons.TurnBack),
    HILL(false, Res.string.easy_hill, FitIcons.Sun),
    STRETCH(true, Res.string.rest_stretch, FitIcons.Straight),
    LEGS_UP(true, Res.string.rest_legs_up, FitIcons.ChevronUp),
    BED(true, Res.string.rest_bed, FitIcons.Moon),
    WALK(true, Res.string.rest_walk, FitIcons.Sun),
    CALL(true, Res.string.rest_call, FitIcons.Heart),
    SHOES(true, Res.string.rest_shoes, FitIcons.Check),
    ;

    companion object {
        /** The day's card, always the same one; null on a day that isn't easy. */
        internal fun of(s: HomeState): EasyCard? {
            val day = s.todayDay ?: return null
            val easy = day.workouts.any { it.role == WorkoutRole.EASY && it.definition.sport == Sport.RUNNING && it.status != ScheduledWorkoutStatus.SKIPPED }
            val rest = !easy && day.restDay && day.workouts.isEmpty() && s.currentPlan?.let { it.startDate <= s.today } == true
            return if (easy || rest) pick(s.today, rest) else null
        }

        /** Every card once before any comes again: 5 shares no factor with how many there are of either kind. */
        internal fun pick(day: LocalDate, rest: Boolean): EasyCard {
            val deck = entries.filter { it.rest == rest }
            return deck[(day.toEpochDays() * 5).mod(deck.size)]
        }
    }
}

/** The day whose card was turned over: it stays so, and the next day's lies face down again. */
class EasyCardBook(private val settings: ReminderSettings) {
    private val _turned = MutableStateFlow(settings.easyCardTurned())
    val turned: StateFlow<LocalDate?> = _turned.asStateFlow()

    fun turn(day: LocalDate?) {
        _turned.value = day
        settings.turnEasyCard(day)
    }
}

/** Face down until tapped; then it turns over. */
@Composable
internal fun EasyDayCard(card: EasyCard, turned: Boolean, onTurn: () -> Unit) {
    val turn = animateFloatAsState(if (turned) 180f else 0f, tween(TURN_MS))
    val face by remember { derivedStateOf { turn.value > 90f } }
    FitCard(
        Modifier.testTag(TestTags.HOME_EASY_CARD).graphicsLayer { rotationX = if (turn.value > 90f) turn.value - 180f else turn.value; cameraDistance = 16f * density },
        onClick = if (turned) null else onTurn, padding = PaddingValues(18.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (face) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(card.icon, null, Modifier.size(32.dp), tint = FitColors.Accent) }
                Text(stringResource(card.text), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            } else {
                Deck(Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (card.rest) Res.string.easy_card_rest else Res.string.easy_card), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(Res.string.easy_card_turn), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                }
            }
        }
    }
}

/** Three cards, one over the other. */
@Composable
private fun Deck(modifier: Modifier) = Canvas(modifier) {
    val card = Size(size.width * 0.56f, size.height * 0.8f)
    val at = Offset((size.width - card.width) / 2, (size.height - card.height) / 2)
    val round = CornerRadius(5.dp.toPx())
    for ((angle, color) in listOf(-16f to FitColors.BarLow, 0f to FitColors.Bar, 14f to FitColors.Accent)) {
        rotate(angle, Offset(size.width / 2, size.height)) { drawRoundRect(color, at, card, round) }
    }
}

private const val TURN_MS = 420
