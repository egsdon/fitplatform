package io.streethold.shared.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SkyHills
import io.streethold.designsystem.part
import io.streethold.domain.ReminderSettings
import io.streethold.shared.record.rememberLocationAccess
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.allow_go
import io.streethold.shared.resources.allow_location
import io.streethold.shared.resources.allow_location_text
import io.streethold.shared.resources.allow_notes_text
import io.streethold.shared.resources.allow_title
import io.streethold.shared.resources.reminder_heading
import io.streethold.shared.ui.SkyTitle
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Whether this phone is still to be asked for location and notifications: once, after signing in. */
class AllowBook(private val settings: ReminderSettings) {
    private val _due = MutableStateFlow(!settings.allowAsked())
    val due: StateFlow<Boolean> = _due.asStateFlow()

    /** The phone asks now: it isn't asked again from here, also where the app is closed before the answer. */
    fun asking() = settings.setAllowAsked(true)

    /** Answered. Without [notes], the ones about followers, which are on by themselves, are off. */
    fun done(notes: Boolean) {
        settings.askFollows(true)
        if (!notes) settings.saveNews(settings.readNews().copy(follows = false))
        skip()
    }

    fun skip() {
        asking()
        _due.value = false
    }
}

/** Asks the phone for location and then for notifications; [onAsked] says whether those may show. */
@Composable
expect fun rememberAskForBoth(onAsked: (notes: Boolean) -> Unit): () -> Unit

/** What the phone is about to ask, and what for. Whatever the answers, the app goes on: a run asks for location again. */
@Composable
fun AllowScreen() {
    val book = koinInject<AllowBook>()
    val location = rememberLocationAccess { }
    // A phone that records runs already was asked for both then.
    val asked = remember { location.allowed() }
    if (asked) {
        LaunchedEffect(book) { book.skip() }
        return
    }
    var asking by rememberSaveable { mutableStateOf(false) }
    val ask = rememberAskForBoth(book::done)
    FitPage(
        sky = true,
        top = { SkyTop(hills = SkyHills.plain(), room = 150.dp) { SkyTitle(stringResource(Res.string.allow_title)) } },
        bar = {},
    ) {
        part(key = "what") {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.allow_location), remark = stringResource(Res.string.allow_location_text), icon = FitIcons.Map) },
                    { FitRow(stringResource(Res.string.reminder_heading), remark = stringResource(Res.string.allow_notes_text), icon = FitIcons.Bell) },
                ),
            )
        }
        part(key = "go", top = 22.dp) {
            FitPrimaryButton(
                stringResource(Res.string.allow_go),
                {
                    // A phone that never answers, as with location switched off for all apps, keeps nobody here.
                    if (asking) book.skip() else {
                        asking = true
                        book.asking()
                        ask()
                    }
                },
                Modifier.fillMaxWidth().testTag(TestTags.ALLOW_GO),
            )
        }
    }
}
