package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_choose_one
import org.jetbrains.compose.resources.stringResource

/** Which activity the detail pane beside the list shows; [id] is null before one is chosen. */
data class Chosen(val id: String?)

/**
 * The latest runs, or only yours. With room for both (a tablet, or a large phone held sideways), the list and the chosen
 * activity sit side by side. Otherwise each activity opens on its own page through [onOpen], as on a phone.
 * An activity chosen in the side-by-side view moves to its own page if the window narrows (rotation, split screen).
 */
@Composable
fun ActivitiesPanes(/** Null on the Feed tab. */ onBack: (() -> Unit)?, /** Only your own runs, without your friends' or the town's news. */ mine: Boolean, onOpen: (String) -> Unit, onWriteGym: (String) -> Unit = {}, onOpenStreets: () -> Unit = {}, onRecord: () -> Unit = {}, onOpenPerson: (String) -> Unit = {}, onEdit: (String) -> Unit = {}, onOpenArea: (String) -> Unit = {}, onOpenPeople: () -> Unit = {}) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < TwoPanesFrom) {
            LaunchedEffect(Unit) {
                chosen?.let { id ->
                    chosen = null
                    onOpen(id)
                }
            }
            ActivitiesScreen(onBack = onBack, mine = mine, onOpen = onOpen, onRecord = onRecord, onOpenPerson = onOpenPerson, onEdit = onEdit, onOpenArea = onOpenArea, onOpenPeople = onOpenPeople)
        } else {
            Row(Modifier.fillMaxSize()) {
                ActivitiesScreen(
                    onBack = onBack,
                    mine = mine,
                    onOpen = { chosen = it },
                    onRecord = onRecord,
                    onOpenPerson = onOpenPerson,
                    onEdit = onEdit,
                    onOpenArea = onOpenArea,
                    onOpenPeople = onOpenPeople,
                    modifier = Modifier.width(ListWidth).fillMaxHeight(),
                    chosen = Chosen(chosen),
                )
                VerticalDivider(color = FitColors.Line)
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    when (val id = chosen) {
                        null -> Text(
                            stringResource(Res.string.activities_choose_one),
                            Modifier.padding(32.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = FitColors.Muted,
                            textAlign = TextAlign.Center,
                        )
                        else -> key(id) { ActivityDetailScreen(id, onBack = { chosen = null }, onOpenActivity = { other -> chosen = other }, onWriteGym = { onWriteGym(id) }, onOpenStreets = onOpenStreets) }
                    }
                }
            }
        }
    }
}

/** The narrowest room for both panes: an 840 dp window (Material's "expanded" width) less the navigation rail. */
private val TwoPanesFrom = 760.dp
private val ListWidth = 360.dp
