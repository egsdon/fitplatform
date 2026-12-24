package io.fitplatform.shared.shoes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.shoes_heading
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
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
