package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.licence_apache
import io.fitplatform.shared.resources.licence_cities
import io.fitplatform.shared.resources.licence_cities_text
import io.fitplatform.shared.resources.licence_font
import io.fitplatform.shared.resources.licence_font_text
import io.fitplatform.shared.resources.licence_roads
import io.fitplatform.shared.resources.licence_roads_text
import io.fitplatform.shared.resources.licence_streets
import io.fitplatform.shared.resources.licence_streets_text
import io.fitplatform.shared.resources.licence_tiles
import io.fitplatform.shared.resources.licence_tiles_text
import io.fitplatform.shared.resources.licence_weather
import io.fitplatform.shared.resources.licence_weather_text
import io.fitplatform.shared.resources.licences_data
import io.fitplatform.shared.resources.licences_software
import io.fitplatform.shared.resources.licences_title
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Whose work the app uses, and on what terms: the credit their licences ask for. A tap opens the source. */
private class Licence(val name: StringResource, val terms: StringResource, val url: String)

private val DATA = listOf(
    Licence(Res.string.licence_weather, Res.string.licence_weather_text, "https://open-meteo.com/en/licence"),
    Licence(Res.string.licence_streets, Res.string.licence_streets_text, "https://www.openstreetmap.org/copyright"),
    Licence(Res.string.licence_tiles, Res.string.licence_tiles_text, "https://openfreemap.org/"),
    Licence(Res.string.licence_cities, Res.string.licence_cities_text, "https://www.geonames.org/"),
    Licence(Res.string.licence_roads, Res.string.licence_roads_text, "https://project-osrm.org/"),
    Licence(Res.string.licence_font, Res.string.licence_font_text, "https://openfontlicense.org/"),
)

/** The libraries inside the app: a name, its terms (none for the Apache licence), and where it lives. */
private val SOFTWARE = listOf(
    Triple("Kotlin, Compose Multiplatform, Ktor", null, "https://github.com/JetBrains"),
    Triple("AndroidX", null, "https://github.com/androidx/androidx"),
    Triple("Koin", null, "https://github.com/InsertKoinIO/koin"),
    Triple("SQLDelight, OkHttp", null, "https://github.com/square"),
    Triple("Multiplatform Settings", null, "https://github.com/russhwolf/multiplatform-settings"),
    Triple("MapLibre Compose", "BSD 3-Clause", "https://github.com/maplibre/maplibre-compose"),
    Triple("MapLibre Native", "BSD 2-Clause", "https://github.com/maplibre/maplibre-native"),
)

@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val title = stringResource(Res.string.licences_title)
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    FitPage(sky = true, top = { SkyTop { SkyTitle(title) } }, bar = { BackButton(onBack) }) {
        part(key = "data") {
            SectionTitle(stringResource(Res.string.licences_data))
            RowsCard(DATA.map { l -> { FitRow(stringResource(l.name), Modifier.testTag(TestTags.LICENCE), remark = stringResource(l.terms), onClick = { open(l.url) }) } })
        }
        part(key = "software", top = 28.dp) {
            SectionTitle(stringResource(Res.string.licences_software))
            RowsCard(SOFTWARE.map { (name, terms, url) -> { FitRow(name, remark = terms ?: stringResource(Res.string.licence_apache), onClick = { open(url) }) } })
        }
    }
}
