package io.streethold.shared.legal

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.account.Terms
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SectionTitle
import io.streethold.designsystem.SmallNote
import io.streethold.designsystem.part
import io.streethold.shared.activities.MapStyle
import io.streethold.shared.profile.AppVersion
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.legal_health
import io.streethold.shared.resources.legal_privacy
import io.streethold.shared.resources.legal_rules
import io.streethold.shared.resources.legal_software
import io.streethold.shared.resources.legal_terms
import io.streethold.shared.resources.legal_title
import io.streethold.shared.resources.licence_cities
import io.streethold.shared.resources.licence_cities_text
import io.streethold.shared.resources.licence_roads
import io.streethold.shared.resources.licence_roads_text
import io.streethold.shared.resources.licence_streets
import io.streethold.shared.resources.licence_streets_text
import io.streethold.shared.resources.licence_weather
import io.streethold.shared.resources.licence_weather_text
import io.streethold.shared.resources.licences_data
import io.streethold.shared.resources.licences_title
import io.streethold.shared.resources.settings_version
import io.streethold.shared.ui.BackButton
import io.streethold.shared.ui.SkyTitle
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Opens a page of the app's server, such as its terms, in the browser. */
@Composable
internal fun rememberServerPages(): (String) -> Unit {
    val links = LocalUriHandler.current
    return remember(links) { { path -> runCatching { links.openUri(MapStyle.server.trimEnd('/') + path) } } }
}

/** About the app, from Settings: its terms, whose data it shows, and which version this is. */
@Composable
fun LegalScreen(onBack: () -> Unit, onOpenCredits: () -> Unit) {
    val open = rememberServerPages()
    val title = stringResource(Res.string.legal_title)
    FitPage(sky = true, top = { SkyTop { SkyTitle(title) } }, bar = { BackButton(onBack) }) {
        part(key = "pages") {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.legal_terms), onClick = { open(Terms.TERMS) }) },
                    { FitRow(stringResource(Res.string.legal_privacy), onClick = { open(Terms.PRIVACY) }) },
                    { FitRow(stringResource(Res.string.legal_rules), onClick = { open(Terms.RULES) }) },
                ),
            )
            SmallNote(stringResource(Res.string.legal_health), Modifier.padding(top = 12.dp))
        }
        part(key = "more", top = 28.dp) {
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.licences_title), Modifier.testTag(TestTags.LICENCES), onClick = onOpenCredits) },
                ),
            )
            val version = koinInject<AppVersion>().name
            if (version.isNotEmpty()) SmallNote(stringResource(Res.string.settings_version, version), Modifier.fillMaxWidth().padding(vertical = 16.dp), align = TextAlign.Center)
        }
    }
}

/** Whose data the app shows, and on what terms: the credit their licences ask for. A tap opens the source. */
private class Credit(val name: StringResource, val terms: StringResource, val url: String)

private val DATA = listOf(
    Credit(Res.string.licence_weather, Res.string.licence_weather_text, "https://registry.opendata.aws/noaa-gfs-bdp-pds/"),
    Credit(Res.string.licence_streets, Res.string.licence_streets_text, "https://www.openstreetmap.org/copyright"),
    Credit(Res.string.licence_cities, Res.string.licence_cities_text, "https://www.geonames.org/"),
    Credit(Res.string.licence_roads, Res.string.licence_roads_text, "https://project-osrm.org/"),
)

@Composable
fun CreditsScreen(onBack: () -> Unit, onOpenSoftware: () -> Unit) {
    val title = stringResource(Res.string.licences_title)
    val links = LocalUriHandler.current
    FitPage(sky = true, top = { SkyTop { SkyTitle(title) } }, bar = { BackButton(onBack) }) {
        part(key = "data") {
            SectionTitle(stringResource(Res.string.licences_data))
            RowsCard(DATA.map { l -> { FitRow(stringResource(l.name), Modifier.testTag(TestTags.LICENCE), remark = stringResource(l.terms), onClick = { runCatching { links.openUri(l.url) } }) } })
        }
        part(key = "software", top = 28.dp) {
            RowsCard(listOf({ FitRow(stringResource(Res.string.legal_software), onClick = onOpenSoftware) }))
        }
    }
}

/** The licences of the libraries inside the app, in full: they ask to come with every copy. */
@Composable
fun SoftwareScreen(onBack: () -> Unit) {
    val title = stringResource(Res.string.legal_software)
    val texts by produceState(emptyList<String>()) { value = Res.readBytes("files/licences.txt").decodeToString().replace("\r", "").split("\n====\n").map(String::trim) }
    FitPage(sky = true, top = { SkyTop { SkyTitle(title) } }, bar = { BackButton(onBack) }) {
        // By paragraph, so that only what is on the screen is laid out.
        texts.forEachIndexed { i, text ->
            text.split(Regex("\n\\s*\n")).forEachIndexed { j, block ->
                part(key = "$i-$j", top = if (j == 0 && i > 0) 40.dp else 10.dp) {
                    if (j == 0 && i > 0) Text(block, style = MaterialTheme.typography.titleLarge) else Text(if (i == 0) block else block.trim().replace(Regex("\\s*\\n\\s*"), " "), style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
                }
            }
        }
    }
}
