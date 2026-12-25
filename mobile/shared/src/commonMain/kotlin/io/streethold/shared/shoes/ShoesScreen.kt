package io.streethold.shared.shoes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.part
import io.streethold.domain.ProfileRepository
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.shoes_heading
import io.streethold.shared.ui.BackButton
import io.streethold.shared.ui.SkyTitle
import io.streethold.shared.ui.SkyTop
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Your shoes, from You. */
@Composable
fun ShoesScreen(onBack: () -> Unit) {
    val profiles = koinInject<ProfileRepository>()
    val profile by remember(profiles) { profiles.observe() }.collectAsStateWithLifecycle(null)
    FitPage(sky = true, top = { SkyTop { SkyTitle(stringResource(Res.string.shoes_heading)) } }, bar = { BackButton(onBack) }) {
        part(key = "shoes") { ShoesPart(profile?.unitSystem ?: UnitSystem.METRIC) }
    }
}
