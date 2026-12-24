package io.fitplatform.shared.town

import io.fitplatform.shared.resolve
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.LampStreet
import io.fitplatform.designsystem.LocalPageTitle
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.SignState
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StreetSign
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.area_defend
import io.fitplatform.shared.resources.area_nobody
import io.fitplatform.shared.resources.area_take
import io.fitplatform.shared.resources.area_theirs
import io.fitplatform.shared.resources.area_threat
import io.fitplatform.shared.resources.area_yours
import io.fitplatform.shared.resources.sign_tonight
import io.fitplatform.shared.resources.street_days_ran
import io.fitplatform.shared.resources.street_lamp_tonight
import io.fitplatform.shared.resources.street_last_days
import io.fitplatform.shared.resources.street_rival_needs
import io.fitplatform.shared.resources.street_to_make
import io.fitplatform.shared.resources.street_to_take
import io.fitplatform.shared.resources.street_you_need
import io.fitplatform.shared.resources.streets_days_left
import io.fitplatform.shared.resources.territory_way
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** One street at night: a lamp for each day you ran it, who holds it, and what decides it. */
@Composable
internal fun StreetScreen(name: String, onBack: () -> Unit, onWay: (String) -> Unit) {
    val vm = koinViewModel<StreetViewModel>(key = name) { parametersOf(name) }
    val s by vm.state.collectAsStateWithLifecycle()
    val street = s.street
    FitPage(
        picture = true,
        top = {
            val title = LocalPageTitle.current
            LaunchedEffect(name) { title?.value = name }
            UnderTheSky(
                // Straight and orange until it is known, but nothing is said about it.
                words = { StreetSign(name, street?.sign() ?: SignState.Yours, Modifier.testTag(TestTags.SCREEN_TITLE).semantics { heading() }, why = street?.let { why(it) }) },
                ground = {
                    if (street != null) LampStreet(
                        street.litLamps(), tonight = street.daysLeft == 0, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = PanelOverlap).testTag(TestTags.STREET_LAMPS),
                        description = pluralStringResource(Res.plurals.street_days_ran, street.days.size, street.days.size),
                    )
                },
            )
        },
        bar = { BackButton(onBack) },
    ) {
        if (street == null) {
            if (s.error == null) loadingPart() else part(key = "failed") { SmallNote(s.error?.resolve().orEmpty()) }
            return@FitPage
        }
        part(key = "days") {
            val rival = street.rival
            val rivalNeeds = street.rivalNeeds
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                Tile(pluralStringResource(Res.plurals.street_days_ran, street.days.size, street.days.size), stringResource(Res.string.street_last_days), tile)
                if (!street.yours) Tile(pluralStringResource(Res.plurals.street_you_need, street.needs, street.needs), stringResource(if (street.owner != null) Res.string.street_to_take else Res.string.street_to_make), tile)
                else if (rival != null && rivalNeeds != null) Tile(pluralStringResource(Res.plurals.street_rival_needs, rivalNeeds, rival, rivalNeeds), stringResource(Res.string.street_to_take), tile)
            }
            if (street.daysLeft == 0) SmallNote(stringResource(Res.string.street_lamp_tonight), Modifier.padding(top = 12.dp))
        }
        s.area?.let { area ->
            part(key = "way", top = 18.dp) {
                val wide = Modifier.fillMaxWidth().testTag(TestTags.STREET_WAY)
                when {
                    !street.yours -> FitPrimaryButton(stringResource(Res.string.area_take), { onWay(area) }, wide)
                    street.sign() == SignState.Loose -> FitPrimaryButton(stringResource(Res.string.area_defend), { onWay(area) }, wide)
                    else -> FitSecondaryButton(stringResource(Res.string.territory_way), { onWay(area) }, wide)
                }
            }
        }
    }
}

@Composable
private fun Tile(title: String, line: String, modifier: Modifier) = FitCard(modifier) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    Text(line, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
}

/** Whose it is, or why it is about to go. */
@Composable
private fun why(s: StreetDto): String = when {
    s.owner != null -> stringResource(Res.string.area_theirs, s.owner!!)
    !s.yours -> stringResource(Res.string.area_nobody)
    s.sign() != SignState.Loose -> stringResource(Res.string.area_yours)
    s.daysLeft == 0 -> stringResource(Res.string.sign_tonight)
    s.rivalNeeds == 1 -> stringResource(Res.string.area_threat, s.rival.orEmpty())
    else -> (s.daysLeft ?: 0).let { pluralStringResource(Res.plurals.streets_days_left, it, it) }
}
