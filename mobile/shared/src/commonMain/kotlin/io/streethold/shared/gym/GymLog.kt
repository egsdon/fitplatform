package io.streethold.shared.gym

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.gym.GymSessionDto
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.FitSecondaryButton
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SectionTitle
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.gym_change
import io.streethold.shared.resources.gym_lifted
import io.streethold.shared.resources.gym_write
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** On a strength session: what you lifted, or the button to write it down. */
@Composable
internal fun GymLogPart(log: GymSessionDto?, units: UnitSystem, onWrite: () -> Unit) {
    if (log == null) {
        FitPrimaryButton(stringResource(Res.string.gym_write), onWrite, Modifier.fillMaxWidth().testTag(TestTags.GYM_WRITE))
        return
    }
    SectionTitle(stringResource(Res.string.gym_lifted))
    RowsCard(log.exercises.map { e -> @Composable { FitRow(e.name, remark = GymFormat.sets(e.sets, units).resolve()) } })
    FitSecondaryButton(stringResource(Res.string.gym_change), onWrite, Modifier.padding(top = 12.dp).fillMaxWidth().testTag(TestTags.GYM_WRITE))
}
