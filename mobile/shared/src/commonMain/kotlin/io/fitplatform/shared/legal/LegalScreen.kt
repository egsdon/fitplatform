package io.fitplatform.shared.legal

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
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.legal_blocked
import io.fitplatform.shared.resources.legal_health
import io.fitplatform.shared.resources.legal_privacy
import io.fitplatform.shared.resources.legal_rules
import io.fitplatform.shared.resources.legal_software
import io.fitplatform.shared.resources.legal_terms
import io.fitplatform.shared.resources.legal_title
import io.fitplatform.shared.resources.licence_cities
import io.fitplatform.shared.resources.licence_cities_text
import io.fitplatform.shared.resources.licence_roads
import io.fitplatform.shared.resources.licence_roads_text
import io.fitplatform.shared.resources.licence_streets
import io.fitplatform.shared.resources.licence_streets_text
import io.fitplatform.shared.resources.licence_tiles
import io.fitplatform.shared.resources.licence_tiles_text
import io.fitplatform.shared.resources.licence_weather
import io.fitplatform.shared.resources.licence_weather_text
import io.fitplatform.shared.resources.licences_data
import io.fitplatform.shared.resources.licences_title
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Opens a page of the app's server, such as its terms, in the browser. */
@Composable
internal fun rememberServerPages(): (String) -> Unit {
    val links = LocalUriHandler.current
    return remember(links) { { path -> runCatching { links.openUri(MapStyle.server.trimEnd('/') + path) } } }
}

@Composable
fun LegalScreen(onBack: () -> Unit, onOpenCredits: () -> Unit, onOpenBlocked: () -> Unit) {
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
                    { FitRow(stringResource(Res.string.legal_blocked), Modifier.testTag(TestTags.SAFETY), onClick = onOpenBlocked) },
                    { FitRow(stringResource(Res.string.licences_title), Modifier.testTag(TestTags.LICENCES), onClick = onOpenCredits) },
                ),
            )
        }
    }
}

/** Whose data the app shows, and on what terms: the credit their licences ask for. A tap opens the source. */
private class Credit(val name: StringResource, val terms: StringResource, val url: String)

private val DATA = listOf(
    Credit(Res.string.licence_weather, Res.string.licence_weather_text, "https://open-meteo.com/en/licence"),
    Credit(Res.string.licence_streets, Res.string.licence_streets_text, "https://www.openstreetmap.org/copyright"),
    Credit(Res.string.licence_tiles, Res.string.licence_tiles_text, "https://openmaptiles.org/"),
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
