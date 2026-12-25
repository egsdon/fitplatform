package io.streethold.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.streethold.designsystem.FitColors
import io.streethold.domain.ActivitySummary
import io.streethold.shared.sky.SkyModel
import io.streethold.designsystem.SkyScene
import io.streethold.designsystem.SkyHills
import io.streethold.designsystem.SkyWeather
import kotlin.math.sin
import org.koin.compose.koinInject

private val CardHills = SkyHills.plain(0.36f)

/**
 * What an activity looks like, across a card: your photos and then where it went, to swipe through; the sky it was done
 * under when it has neither.
 */
@Composable
internal fun RunMedia(a: ActivitySummary, modifier: Modifier = Modifier) {
    val route = rememberRoute(a.polyline)
    val photos = a.photos
    val pages = photos.size + if (route != null) 1 else 0
    Box(modifier) {
        when {
            pages == 0 -> {
                val sky = koinInject<SkyModel>()
                val time = remember(a.id, a.startAt) { sky.timeOf(a) }
                SkyScene(CardHills, Modifier.fillMaxSize(), time, SkyWeather.CLEAR, living = false)
            }
            pages == 1 && route != null -> RunMap(route)
            pages == 1 -> RunPhoto(a.id, photos.first(), Modifier.fillMaxSize())
            else -> {
                val pager = rememberPagerState { pages }
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos.getOrNull(it) ?: "map" }) { page ->
                    photos.getOrNull(page)?.let { RunPhoto(a.id, it, Modifier.fillMaxSize()) } ?: route?.let { RunMap(it) }
                }
                Dots(pager, pages)
            }
        }
    }
}

/** Where a run went, across a card. [whole]: with the place it started; not where the ends are cut off. */
@Composable
internal fun RunMap(route: RouteGeometry, modifier: Modifier = Modifier.fillMaxSize(), whole: Boolean = true) = RoutePicture(
    route, modifier, startDot = whole, padding = PaddingValues(start = 28.dp, top = 28.dp, end = 28.dp, bottom = 36.dp), lineWidth = 4.dp, creditBottom = 8.dp,
)

@Composable
internal fun BoxScope.Dots(pager: PagerState, pages: Int) {
    Row(
        Modifier.align(Alignment.TopEnd).padding(12.dp).background(FitColors.Ground.copy(alpha = 0.6f), CircleShape).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(pages) { i -> Box(Modifier.size(6.dp).background(if (i == pager.currentPage) FitColors.White else FitColors.White.copy(alpha = 0.4f), CircleShape)) }
    }
}

private val TileHills = SkyHills.plain(0.36f).copy(
    near = { x, _ -> 7 + 3 * sin(x / 20) }, pines = false, horizon = 26.dp, sunHeight = 28.dp, sunRadius = 8.dp, margin = 18.dp,
)

/** The sky an activity started under, at its own hour and over where it was; still, however many are in a list. */
@Composable
internal fun ActivityTile(a: ActivitySummary, modifier: Modifier = Modifier) {
    val sky = koinInject<SkyModel>()
    val time = remember(a.id, a.startAt) { sky.timeOf(a) }
    SkyScene(TileHills, modifier.size(70.dp).clip(MaterialTheme.shapes.medium), time, SkyWeather.CLEAR, living = false)
}
