package io.fitplatform.shared.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.ClockHouse
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.House
import io.fitplatform.designsystem.HouseTime
import io.fitplatform.designsystem.LowHouse
import io.fitplatform.designsystem.RestTree
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.high
import io.fitplatform.designsystem.windows
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.sportIcon
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.calendar_next_week
import io.fitplatform.shared.resources.home_rest_short
import io.fitplatform.shared.resources.plan_race_week
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.stringResource

/** Under the houses: the day and its number. */
private val WORDS = 54.dp

/** As high as a tree or a low house needs. */
private val LOWEST = 64.dp

/** The week as a street of seven houses under the evening sky. It is as high as its tallest house needs. */
@Composable
internal fun WeekStreetTop(street: List<StreetDay>, s: CalendarUiState, onDay: (StreetDay) -> Unit, words: @Composable ColumnScope.() -> Unit) {
    val miles = s.units == UnitSystem.IMPERIAL
    val houses = remember(street, miles) { street.map { d -> (d.plot as? Plot.Run)?.let { windows(it.plannedM, it.ranM, miles) } } }
    val tallest = houses.maxOf { it?.high ?: LOWEST }.coerceAtLeast(LOWEST)
    val under = WORDS * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val matched = s.week.matchedActivities()
    SkyTop(
        hills = remember(under) { SkyHills.behind({ _, _ -> under.value }, lift = under.value) }, room = under + tallest + 26.dp,
        ground = {
            Row(Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().height(under + tallest).padding(horizontal = 10.dp)) {
                street.forEachIndexed { i, d ->
                    val text = dayDescription(d.date, d.day, s.today, matched).resolve()
                    Column(
                        Modifier.weight(1f).fillMaxHeight().testTag(TestTags.CALENDAR_DAY)
                            .clearAndSetSemantics { contentDescription = text; role = Role.Button; onClick { onDay(d); true } }
                            .clickable(remember { MutableInteractionSource() }, indication = null) { onDay(d) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(tallest), Alignment.BottomCenter) {
                            when (val p = d.plot) {
                                is Plot.Run -> House(houses[i]!!, d.time, "")
                                is Plot.Timed -> ClockHouse(TrainingFormat.hoursMinutesShort(p.seconds).resolve(), p.done, d.time, "")
                                is Plot.Other -> LowHouse(sportIcon(p.sport), p.done, d.time, "")
                                Plot.Rest -> RestTree("")
                                Plot.Nothing -> Unit
                            }
                        }
                        DayWords(d, s.units)
                    }
                }
            }
        },
        content = words,
    )
}

@Composable
private fun DayWords(d: StreetDay, units: UnitSystem) {
    val today = d.time == HouseTime.TODAY
    Text(
        TrainingFormat.shortDayName(d.date.dayOfWeek).resolve(), Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.labelMedium, color = if (today) FitColors.Accent else FitColors.Muted, maxLines = 1, softWrap = false,
    )
    val value = when (val p = d.plot) {
        is Plot.Run -> dayNumber(if (p.ranM > 0) p.ranM else p.plannedM ?: 0.0, units)
        Plot.Rest -> stringResource(Res.string.home_rest_short)
        else -> return
    }
    // Neither rest nor a day gone by without its run asks for anything.
    val quiet = d.plot == Plot.Rest || d.time == HouseTime.PAST && (d.plot as? Plot.Run)?.ranM == 0.0
    Text(value, style = MaterialTheme.typography.titleSmall, color = if (today) FitColors.Accent else if (quiet) FitColors.Muted else FitColors.White, maxLines = 1, softWrap = false)
}

/** The coming weeks as small streets, the race with its flag. A tap goes there. */
@Composable
internal fun UpTheRoad(ahead: List<AheadWeek>, today: LocalDate, onWeek: (LocalDate) -> Unit) {
    val across = if (LocalDensity.current.fontScale > 1.3f) 2 else AHEAD
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ahead.chunked(across).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { w ->
                    Column(Modifier.weight(1f).clickable(role = Role.Button) { onWeek(w.monday) }.semantics(mergeDescendants = true) { }.testTag(TestTags.AHEAD_WEEK)) {
                        SmallStreet(w)
                        val name = when {
                            w.race != null -> stringResource(Res.string.plan_race_week)
                            TrainingFormat.monday(today).daysUntil(w.monday) == 7 -> stringResource(Res.string.calendar_next_week)
                            else -> Dates.dayMonth(w.monday).resolve()
                        }
                        Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = if (w.race != null) FitColors.Accent else FitColors.Muted, maxLines = 1, softWrap = false)
                        w.volume?.let { Text(it.resolve(), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SmallStreet(w: AheadWeek) = Spacer(
    Modifier.fillMaxWidth().height(50.dp).drawBehind {
        val slot = size.width / 7
        val foot = size.height - 2.dp.toPx()
        val highest = size.height - 14.dp.toPx()
        w.days.forEachIndexed { i, share ->
            val x = slot * i + slot * 0.14f
            val wide = slot * 0.72f
            val race = i == w.race
            when {
                race -> {
                    val pole = x + wide / 2
                    drawRect(TownColors.Yours, Offset(x, foot - highest * 0.6f), Size(wide, highest * 0.6f))
                    drawLine(TownColors.Yours, Offset(pole, foot - highest * 0.6f), Offset(pole, 0f), 1.5.dp.toPx())
                    drawPath(Path().apply { moveTo(pole, 0f); lineTo(pole - 11.dp.toPx(), 5.dp.toPx()); lineTo(pole, 10.dp.toPx()); close() }, TownColors.Yours)
                }
                share > 0f -> (highest * share.coerceAtLeast(0.14f)).let { h -> drawRoundRect(FitColors.Bar, Offset(x, foot - h), Size(wide, h), CornerRadius(1.dp.toPx())) }
                else -> drawCircle(TownColors.Tree, 2.5.dp.toPx(), Offset(x + wide / 2, foot - 2.5.dp.toPx()))
            }
        }
        drawLine(FitColors.Bar, Offset(0f, foot), Offset(size.width, foot), 2.dp.toPx())
    },
)
