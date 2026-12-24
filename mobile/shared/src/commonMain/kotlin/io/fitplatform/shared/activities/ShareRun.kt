package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSwitchRow
import io.fitplatform.designsystem.LocalAppearDelay
import io.fitplatform.designsystem.LocalPageEntrance
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.film.Film
import io.fitplatform.shared.film.FilmMaking
import io.fitplatform.shared.film.FilmPlayer
import io.fitplatform.shared.film.WayEnds
import io.fitplatform.shared.film.rememberFilmScene
import io.fitplatform.shared.film.rememberFilmSharer
import io.fitplatform.shared.film.share
import io.fitplatform.shared.resources.film_failed
import io.fitplatform.shared.resources.share_as_film
import io.fitplatform.shared.resources.share_as_picture
import io.fitplatform.shared.resources.share_hide
import io.fitplatform.shared.ui.fullScreenDialog
import io.fitplatform.contracts.api.activity.garminAttribution
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.share_button
import io.fitplatform.shared.resources.share_failed
import io.fitplatform.shared.resources.share_picture
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Said when the picture couldn't be made or handed to the share sheet. */
val PICTURE_NOT_SHARED: UiText = uiText(Res.string.share_failed)

/**
 * Returns a function that hands a picture to the phone's share sheet as a PNG named [name] (Android: the system's
 * chooser; iOS: the share sheet, which can also save it to Photos). [onError] hears when that couldn't be done.
 */
@Composable
expect fun rememberPictureSharer(onError: (UiText) -> Unit): (picture: ImageBitmap, name: String) -> Unit

/**
 * A run as a picture to send: its map and route, how far, and how long and how fast, shown as it will be sent, with
 * one button that sends it. What is on the screen is what is sent: the picture is recorded as it is drawn.
 */
@Composable
fun ShareRunDialog(summary: ActivitySummary, whole: RouteGeometry?, units: UnitSystem, zone: TimeZone, wholeFilm: Film? = null, filmFirst: Boolean = false, onClose: () -> Unit) {
    var asFilm by remember { mutableStateOf(filmFirst) }
    var hideEnds by rememberSaveable { mutableStateOf(true) }
    val route = remember(whole, hideEnds) { if (hideEnds) whole?.let(WayEnds::cut) else whole }
    val film = remember(wholeFilm, hideEnds) { if (hideEnds) wholeFilm?.withoutEnds() else wholeFilm }
    val scene = if (film != null) rememberFilmScene(film, summary, units, zone) else null
    val shown = scene?.takeIf { asFilm }
    var made by remember { mutableFloatStateOf(0f) }
    val shareFilm = rememberFilmSharer()
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<UiText?>(null) }
    var busy by remember { mutableStateOf(false) }
    val share = rememberPictureSharer { error = it }
    val start = ActivityFormat.localStart(summary.startAt, summary.utcOffsetS, zone)
    val name = "run-${start.date}"
    Dialog(onDismissRequest = onClose, properties = fullScreenDialog()) {
        CompositionLocalProvider(LocalPageEntrance provides null, LocalAppearDelay provides null) {
            Column(
                Modifier.fillMaxSize().background(FitColors.Ground).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth()) { RoundButton(FitIcons.Close, stringResource(Res.string.map_close), onClose) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    val ratio = if (shown != null) 9f / 16f else if (route != null) 4f / 5f else 1f
                    val width = minOf(maxWidth, maxHeight * ratio, 440.dp)
                    if (shown != null) FilmPlayer(shown, still = busy, Modifier.size(width, width / ratio).clip(MaterialTheme.shapes.large).testTag(TestTags.FILM)) else RunPicture(
                        summary, route, units, zone,
                        Modifier.size(width, width / ratio).clip(MaterialTheme.shapes.large)
                            // Recorded without the rounded corners the screen gives it: the picture sent is square-cornered.
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }
                            .testTag(TestTags.SHARE_PREVIEW),
                    )
                }
                if (scene != null && !busy) {
                    FitSegments(
                        listOf(false to stringResource(Res.string.share_as_picture), true to stringResource(Res.string.share_as_film)), asFilm,
                        { asFilm = it; error = null }, Modifier.padding(bottom = 12.dp), tag = { if (it) TestTags.SHARE_AS_FILM else TestTags.SHARE_AS_PICTURE },
                    )
                }
                if (shown != null && busy) {
                    FilmMaking(made)
                }
                if (whole != null && !busy) FitSwitchRow(stringResource(Res.string.share_hide), hideEnds, { hideEnds = it }, Modifier.widthIn(max = 440.dp).padding(bottom = 6.dp).testTag(TestTags.SHARE_HIDE))
                error?.let { Text(it.resolve(), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
                FitPrimaryButton(
                    stringResource(Res.string.share_button),
                    onClick = {
                        error = null
                        busy = true
                        scope.launch {
                            if (shown != null) {
                                made = 0f
                                if (!shareFilm.share(shown, name) { made = it }) error = uiText(Res.string.film_failed)
                                busy = false
                                return@launch
                            }
                            val picture = runCatching { layer.toImageBitmap() }.getOrNull()
                            if (picture == null) error = PICTURE_NOT_SHARED else share(picture, name)
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.SHARE_PICTURE),
                    loading = busy,
                )
            }
        }
    }
}

/** What the picture shows: the map with the route on top, then the day, the distance large and the main numbers. */
@Composable
fun RunPicture(summary: ActivitySummary, route: RouteGeometry?, units: UnitSystem, zone: TimeZone, modifier: Modifier = Modifier) {
    val start = ActivityFormat.localStart(summary.startAt, summary.utcOffsetS, zone)
    val thisYear = ServerClock.now().toLocalDateTime(zone).year
    val size = (ActivityFormat.size(summary, units) ?: ActivityFormat.sportLabel(summary.sport)).resolve()
    val description = stringResource(Res.string.share_picture)
    Column(modifier.background(FitColors.Top)) {
        if (route != null) {
            CompositionLocalProvider(LocalCreditStays provides true) {
                RoutePicture(
                    route, Modifier.fillMaxWidth().weight(1f),
                    padding = PaddingValues(28.dp), lineWidth = 4.dp, creditBottom = 6.dp, description = description,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().then(if (route == null) Modifier.weight(1f) else Modifier).padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = if (route == null) Arrangement.Center else Arrangement.Top,
        ) {
            Text(
                listOfNotNull(Dates.fullDate(start.date, thisYear).resolve(), summary.name.ifBlank { null }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1,
            )
            Text(size, style = if (size.length <= 8) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge, maxLines = 1, softWrap = false)
            Spacer(Modifier.height(10.dp))
            StatGrid(mainStats(summary, units), style = MaterialTheme.typography.titleLarge)
            // Garmin asks that what shows its data name the device.
            garminAttribution(summary.source, summary.device)?.let {
                Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelSmall, color = FitColors.Muted)
            }
        }
    }
}
