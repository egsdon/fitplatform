package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.contracts.api.journey.NewLetterRequest
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.letter_hint
import io.fitplatform.shared.resources.letter_note
import io.fitplatform.shared.resources.letter_opens
import io.fitplatform.shared.resources.letter_seal
import io.fitplatform.shared.resources.letter_title
import io.fitplatform.shared.resources.letter_write
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The letter to race day, as far as this phone knows. */
data class LetterState(val known: Boolean = false, val letter: LetterDto? = null, val busy: Boolean = false, val error: UiText? = null)

/** A letter to yourself: written before the race, closed until its morning, then open here. */
@Composable
internal fun RaceLetter(s: RaceUiState, canWrite: Boolean, onWrite: (String, () -> Unit) -> Unit) {
    val letter = s.letter.letter
    val text = letter?.text
    var writing by rememberSaveable { mutableStateOf(false) }
    when {
        letter != null && text != null -> {
            SectionTitle(stringResource(Res.string.letter_title), remark = Dates.date(letter.writtenAt.toLocalDateTime(s.zone).date, s.today.year).resolve())
            FitCard(Modifier.fillMaxWidth().testTag(TestTags.RACE_LETTER)) { Text(text, style = MaterialTheme.typography.bodyLarge) }
        }
        letter != null -> RowsCard(
            listOf({
                FitRow(
                    stringResource(Res.string.letter_title), Modifier.testTag(TestTags.RACE_LETTER),
                    remark = stringResource(Res.string.letter_opens, Dates.dayMonthLong(letter.opensOn, s.today.year).resolve()), icon = FitIcons.Lock,
                )
            }),
        )
        canWrite -> RowsCard(listOf({ FitRow(stringResource(Res.string.letter_write), Modifier.testTag(TestTags.RACE_LETTER), icon = FitIcons.Edit, onClick = { writing = true }) }))
    }
    if (writing) {
        var words by rememberSaveable { mutableStateOf("") }
        FitSheet(
            title = stringResource(Res.string.letter_write),
            onDismiss = { writing = false },
            subtitle = stringResource(Res.string.letter_note),
            buttons = { sheet ->
                FitPrimaryButton(
                    stringResource(Res.string.letter_seal), { onWrite(words) { sheet.close() } },
                    Modifier.weight(1f).testTag(TestTags.LETTER_SEAL), enabled = words.isNotBlank() && !s.letter.busy,
                )
            },
        ) {
            s.letter.error?.let { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) }
            FitTextField(words, { words = it.take(NewLetterRequest.MAX_TEXT) }, stringResource(Res.string.letter_hint), Modifier.testTag(TestTags.LETTER_TEXT), maxLines = 10)
        }
    }
}
