package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitSwitchRow
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.profile.rememberPhotoPicker
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_save
import io.fitplatform.shared.resources.photo_gallery
import io.fitplatform.shared.resources.photo_remove
import io.fitplatform.shared.resources.photo_take
import io.fitplatform.shared.resources.run_edit
import io.fitplatform.shared.resources.run_hidden
import io.fitplatform.shared.resources.run_name
import io.fitplatform.shared.resources.run_note
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** The activity's name, a note and photos. A photo is sent as soon as it is picked; the words with Save. */
@Composable
internal fun EditRunSheet(a: ActivitySummary, story: StoryState, vm: ActivityDetailViewModel, onDismiss: () -> Unit) {
    var name by rememberSaveable(a.id) { mutableStateOf(a.name) }
    var note by rememberSaveable(a.id) { mutableStateOf(a.note.orEmpty()) }
    var hidden by rememberSaveable(a.id) { mutableStateOf(a.hidden) }
    val picker = rememberPhotoPicker(onPicked = vm::addPhoto, onError = vm::photoFailed)
    FitSheet(
        title = stringResource(Res.string.run_edit),
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(
                stringResource(Res.string.account_save), { vm.saveStory(name, note, hidden) { sheet.close() } },
                Modifier.weight(1f).testTag(TestTags.RUN_SAVE), enabled = name.isNotBlank() && !story.busy,
            )
        },
    ) {
        story.error?.let { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (story.busy) Box(Modifier.size(TILE).background(FitColors.Raised, MaterialTheme.shapes.medium), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = FitColors.Muted, strokeWidth = 2.dp)
            }
            if (!story.busy && a.photos.size < ApiPaths.ACTIVITY_MAX_PHOTOS) {
                picker.fromCamera?.let { Add(FitIcons.Camera, stringResource(Res.string.photo_take), onClick = it) }
                Add(FitIcons.Picture, stringResource(Res.string.photo_gallery), Modifier.testTag(TestTags.RUN_ADD_PHOTO), picker.fromGallery)
            }
            a.photos.forEach { photo ->
                Box(Modifier.size(TILE).clip(MaterialTheme.shapes.medium)) {
                    RunPhoto(a.id, photo, Modifier.fillMaxSize())
                    RoundButton(
                        FitIcons.Close, stringResource(Res.string.photo_remove), { vm.removePhoto(photo) },
                        Modifier.align(Alignment.TopEnd), container = FitColors.Ground.copy(alpha = 0.6f), enabled = !story.busy,
                    )
                }
            }
        }
        FitTextField(name, { name = it.take(ActivityChangeRequest.MAX_NAME) }, stringResource(Res.string.run_name), Modifier.testTag(TestTags.RUN_NAME))
        FitTextField(note, { note = it.take(ActivityChangeRequest.MAX_NOTE) }, stringResource(Res.string.run_note), Modifier.padding(top = 12.dp).testTag(TestTags.RUN_NOTE), maxLines = 5)
        FitSwitchRow(stringResource(Res.string.run_hidden), hidden, { hidden = it }, Modifier.padding(top = 8.dp).testTag(TestTags.RUN_HIDDEN))
    }
}

private val TILE = 104.dp

@Composable
private fun Add(icon: ImageVector, name: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(TILE).clip(MaterialTheme.shapes.medium).background(FitColors.Raised).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Icon(icon, name, tint = FitColors.White)
    }
}
