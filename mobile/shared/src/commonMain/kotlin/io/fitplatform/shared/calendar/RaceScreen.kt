package io.fitplatform.shared.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.LocalSky
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.part
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.WeatherKind
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.best_degrees
import io.fitplatform.shared.resources.days_to_go
import io.fitplatform.shared.resources.home_rest_day_title
import io.fitplatform.shared.resources.plan_not_loaded
import io.fitplatform.shared.resources.plan_race_day
import io.fitplatform.shared.resources.plan_race_pace_small
import io.fitplatform.shared.resources.plan_target_small
import io.fitplatform.shared.resources.plan_weeks_small
import io.fitplatform.shared.resources.profile_kilometres
import io.fitplatform.shared.resources.profile_miles
import io.fitplatform.shared.resources.race_chance_rain
import io.fitplatform.shared.resources.race_clock
import io.fitplatform.shared.resources.race_course
import io.fitplatform.shared.resources.race_even
import io.fitplatform.shared.resources.race_faster_finish
import io.fitplatform.shared.resources.race_finish
import io.fitplatform.shared.resources.race_over
import io.fitplatform.shared.resources.race_pace
import io.fitplatform.shared.resources.race_pacing
import io.fitplatform.shared.resources.race_runs_left
import io.fitplatform.shared.resources.race_see_plan
import io.fitplatform.shared.resources.race_so_far
import io.fitplatform.shared.resources.race_the_day
import io.fitplatform.shared.resources.race_the_temperature
import io.fitplatform.shared.resources.race_today
import io.fitplatform.shared.resources.race_tomorrow
import io.fitplatform.shared.resources.race_until_then
import io.fitplatform.shared.resources.race_weather
import io.fitplatform.shared.resources.race_weather_place
import io.fitplatform.shared.resources.race_week
import io.fitplatform.shared.resources.race_wind
import io.fitplatform.shared.resources.race_wind_kmh
import io.fitplatform.shared.resources.race_wind_mph
import io.fitplatform.shared.resources.sky_clear
import io.fitplatform.shared.resources.sky_clouds
import io.fitplatform.shared.resources.sky_rain
import io.fitplatform.shared.resources.sky_snow
import io.fitplatform.shared.resources.workout_steps_of
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.rememberGoing
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Whether the race of this plan is still ahead, to have a page of its own. */
internal fun PlanSummary.raceAhead(today: LocalDate, within: Int = Int.MAX_VALUE): Boolean = (status == PlanStatus.ACTIVE || status == PlanStatus.PAUSED) && raceDate.let { it != null && it >= today && today.daysUntil(it) <= within }

/** The race a plan leads up to: how long until then, the weather that day, and where the clock should stand along the way. */
@Composable
fun RaceScreen(planId: String, onBack: () -> Unit, onOpenWorkout: (String) -> Unit, onOpenPlan: () -> Unit) {
    val vm = koinViewModel<RaceViewModel>(key = "race-$planId") { parametersOf(planId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val plan = s.plan
    val race = plan?.summary?.raceDate
    FitPage(
        sky = true,
        top = { if (plan != null && race != null) RaceTop(plan.summary, race, s) else SkyTop { SkyTitle(stringResource(Res.string.plan_race_day)) } },
        bar = { BackButton(onBack) },
    ) {
        if (plan == null || race == null) {
            if (s.loading) loadingPart() else part(key = "failed") {
                EmptyState(
                    icon = FitIcons.Calendar, title = stringResource(Res.string.plan_not_loaded), message = s.message?.resolve().orEmpty(),
                    action = { FitPrimaryButton(stringResource(Res.string.action_try_again), vm::load) },
                )
            }
            return@FitPage
        }
        val p = plan.summary
        val toGo = s.today.daysUntil(race)
        part(key = "numbers", top = 14.dp) { RaceNumbers(p, s) }
        if (toGo in 0..Race.LAST_DAYS) part(key = "week", top = 28.dp) { RaceWeek(plan, race, s.today, s.units, onOpenWorkout) }
        val canWrite = s.letter.known && toGo > 0
        if (s.letter.letter != null || canWrite) part(key = "letter", top = if (s.letter.letter?.text != null) 28.dp else 16.dp) { RaceLetter(s, canWrite, vm::writeLetter) }
        s.weather?.takeIf { toGo >= 0 }?.let { w -> part(key = "weather", top = 28.dp) { RaceWeather(w, s.units) } }
        val meters = TrainingFormat.raceMeters(p.goal)
        val target = p.targetTimeSeconds
        if (meters != null && target != null) part(key = "course", top = 28.dp) { Course(meters, target, s.units) }
        val toDo = Race.toDo(plan, s.today)
        if (toDo.isNotEmpty() && toGo > Race.LAST_DAYS) part(key = "until", top = 28.dp) { UntilThen(toDo, s.units) }
        part(key = "plan", top = 28.dp) { RowsCard(listOf({ FitRow(stringResource(Res.string.race_see_plan), icon = FitIcons.Calendar, onClick = onOpenPlan) })) }
    }
}

/** The way up to the race, orange as far as you have come, under the sky of its own morning: lighter every day. */
@Composable
private fun RaceTop(p: PlanSummary, race: LocalDate, s: RaceUiState) {
    val progress = Race.progress(p, s.today)
    val living = LocalSky.current.living
    val sky = remember(race, progress, s.zone, s.place, s.weather, living) { Race.sky(race, progress, s.zone, s.place, s.weather, living) }
    val at = 0.06f + (GoalFlag.at - 0.06f) * progress
    SkyTop(
        Modifier.testTag(TestTags.RACE_TOP), goalHills(p.goal), room = 190.dp, sky = sky,
        lines = remember(at) { listOf(SkyLine(TrailColor, to = GoalFlag.at, dotted = true), SkyLine(FitColors.Accent, to = at)) },
        dots = remember(at) { listOf(GoalFlag, SkyDot(at, 8.dp, FitColors.Accent, pulse = true)) },
        gone = rememberGoing(at),
    ) {
        SkyTitle(
            daysToGo(s.today.daysUntil(race)),
            stringResource(Res.string.race_the_day, TrainingFormat.goal(p.goal).resolve(), Dates.weekday(race.dayOfWeek).resolve(), Dates.dayMonthLong(race, s.today.year).resolve()),
        )
    }
}

@Composable
private fun daysToGo(days: Int): String = when {
    days < 0 -> stringResource(Res.string.race_over)
    days == 0 -> stringResource(Res.string.race_today)
    days == 1 -> stringResource(Res.string.race_tomorrow)
    else -> pluralStringResource(Res.plurals.days_to_go, days, days)
}

@Composable
private fun RaceNumbers(p: PlanSummary, s: RaceUiState) {
    val (n, of) = planWeek(p, TrainingFormat.monday(s.today))
    StatGrid(
        listOfNotNull(
            p.targetTimeSeconds?.let { StatValue(TrainingFormat.clock(it), stringResource(Res.string.plan_target_small)) },
            p.goalPaceSecondsPerKm?.let { StatValue(WorkoutDrafts.paceText(it, s.units), stringResource(Res.string.plan_race_pace_small)) },
            StatValue(if (n in 1..of) stringResource(Res.string.workout_steps_of, n, of) else "$of", stringResource(Res.string.plan_weeks_small)),
        ),
    )
}

/** The day's forecast, for where the last runs were: the race itself may be elsewhere. */
@Composable
private fun RaceWeather(w: DayWeather, units: UnitSystem) {
    val sky = stringResource(
        when (w.kind) {
            WeatherKind.CLEAR -> Res.string.sky_clear
            WeatherKind.CLOUDS -> Res.string.sky_clouds
            WeatherKind.RAIN -> Res.string.sky_rain
            WeatherKind.SNOW -> Res.string.sky_snow
        },
    )
    SectionTitle(stringResource(Res.string.race_weather), remark = sky)
    val low = degrees(w.lowC, units)
    val high = degrees(w.highC, units)
    StatGrid(
        listOfNotNull(
            StatValue(if (low == high) stringResource(Res.string.best_degrees, "$high") else "$low–" + stringResource(Res.string.best_degrees, "$high"), stringResource(Res.string.race_the_temperature)),
            w.rainChance?.let { StatValue("$it%", stringResource(Res.string.race_chance_rain)) },
            StatValue(
                if (units == UnitSystem.IMPERIAL) stringResource(Res.string.race_wind_mph, "${(w.windKmh * 1000 / Units.METERS_PER_MILE).roundToInt()}")
                else stringResource(Res.string.race_wind_kmh, "${w.windKmh.roundToInt()}"),
                stringResource(Res.string.race_wind),
            ),
        ),
        Modifier.testTag(TestTags.RACE_WEATHER),
    )
    SmallNote(stringResource(Res.string.race_weather_place), Modifier.padding(top = 10.dp))
}

private fun degrees(c: Double, units: UnitSystem): Int = (if (units == UnitSystem.IMPERIAL) c * 9 / 5 + 32 else c).roundToInt()

/** The race from start to finish under a finger: how far, what the clock should say there, and the pace. */
@Composable
private fun Course(meters: Int, target: Int, units: UnitSystem) {
    var pacing by rememberSaveable { mutableStateOf(Pacing.EVEN) }
    val splits = remember(meters, target, pacing, units) { Race.splits(meters, target, pacing, units) }
    var at by rememberSaveable(units) { mutableIntStateOf(splits.size / 2) }
    val split = splits[at.coerceIn(splits.indices)]
    SectionTitle(stringResource(Res.string.race_pacing), remark = WorkoutWords.paceUnit(Sport.RUNNING, units).resolve())
    FitSegments(
        listOf(Pacing.EVEN to stringResource(Res.string.race_even), Pacing.FASTER_FINISH to stringResource(Res.string.race_faster_finish)), pacing, { pacing = it },
        Modifier.testTag(TestTags.RACE_PACING), container = FitColors.Top,
    )
    FitCard(Modifier.padding(top = 12.dp).testTag(TestTags.RACE_COURSE)) {
        val where = place(split, units).resolve()
        val clock = TrainingFormat.clock(split.clock)
        val pace = WorkoutDrafts.paceText(split.secondsPerKm, units)
        StatGrid(listOf(StatValue(where, stringResource(Res.string.race_so_far)), StatValue(clock, stringResource(Res.string.race_clock)), StatValue(pace, stringResource(Res.string.race_pace))))
        val name = stringResource(Res.string.race_course)
        Canvas(
            Modifier.padding(top = 10.dp).fillMaxWidth().height(48.dp)
                .semantics {
                    contentDescription = name
                    stateDescription = "$where, $clock"
                    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..splits.lastIndex.toFloat(), (splits.size - 2).coerceAtLeast(0))
                    setProgress { v -> at = v.roundToInt().coerceIn(splits.indices); true }
                }
                .pointerInput(splits) { detectHorizontalDragGestures { change, _ -> at = nearest(splits, change.position.x / size.width) } }
                .pointerInput(splits) { detectTapGestures { at = nearest(splits, it.x / size.width) } },
        ) {
            val r = 11.dp.toPx()
            val y = size.height / 2
            fun x(s: Split) = r + (size.width - 2 * r) * (s.meters / meters).toFloat()
            drawLine(FitColors.Field, Offset(r, y), Offset(size.width - r, y), 8.dp.toPx(), StrokeCap.Round)
            drawLine(FitColors.Accent, Offset(r, y), Offset(x(split), y), 8.dp.toPx(), StrokeCap.Round)
            splits.forEachIndexed { i, s -> if (i > at && !s.finish) drawCircle(FitColors.Muted, 1.5.dp.toPx(), Offset(x(s), y)) }
            drawCircle(FitColors.White, 4.dp.toPx(), Offset(size.width - r, y))
            drawCircle(FitColors.White, r, Offset(x(split), y))
            drawCircle(FitColors.Accent, r - 3.dp.toPx(), Offset(x(split), y))
        }
        Race.shown(splits).forEach { s ->
            RowLine()
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(if (s.finish) stringResource(Res.string.race_finish) else place(s, units).resolve(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(TrainingFormat.clock(s.clock), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private fun place(s: Split, units: UnitSystem): UiText {
    val unit = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val whole = (s.meters / unit).roundToInt()
    return ActivityFormat.distanceUnit(if (s.finish) ActivityFormat.distanceNumber(s.meters, units) else UiText.Number("$whole"), units)
}

/** The mark nearest to [share] of the way across. */
internal fun nearest(splits: List<Split>, share: Float): Int {
    val all = splits.last().meters
    return splits.indices.minBy { kotlin.math.abs(splits[it].meters / all - share) }
}

/** The last week, day by day: the run or rest, and the one thing to see to. */
@Composable
private fun RaceWeek(plan: Plan, race: LocalDate, today: LocalDate, units: UnitSystem, onOpenWorkout: (String) -> Unit) {
    SectionTitle(stringResource(Res.string.race_week))
    Column(Modifier.testTag(TestTags.RACE_WEEK)) {
        Race.week(plan, race).forEachIndexed { i, (day, workouts) ->
            if (i > 0) RowLine()
            val open = workouts.firstOrNull()?.let { w -> Modifier.clickable(role = Role.Button) { onOpenWorkout(w.id) } } ?: Modifier.semantics(mergeDescendants = true) { }
            Row(
                Modifier.fillMaxWidth().then(open).alpha(if (day < today) 0.45f else 1f).heightIn(min = 64.dp).padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    TrainingFormat.shortDayName(day.dayOfWeek).resolve(), Modifier.width(44.dp).alignByBaseline(),
                    style = MaterialTheme.typography.titleSmall, color = if (day == today) FitColors.Accent else FitColors.Muted,
                )
                Column(Modifier.weight(1f).alignByBaseline()) {
                    val what = when {
                        day == race -> stringResource(Res.string.plan_race_day)
                        workouts.isEmpty() -> stringResource(Res.string.home_rest_day_title)
                        else -> workouts.map { WorkoutWords.nameAndSize(it, units).resolve() }.joinToString(", ")
                    }
                    Text(what, style = MaterialTheme.typography.titleMedium)
                    Race.tip(day.daysUntil(race), plan.summary.goal)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
                }
            }
        }
    }
}

/** What is still to run before the race. */
@Composable
private fun UntilThen(toDo: List<PlannedWorkout>, units: UnitSystem) {
    val meters = toDo.sumOf { it.estimate.distanceMeters ?: 0 }
    SectionTitle(stringResource(Res.string.race_until_then))
    StatGrid(
        listOfNotNull(
            StatValue("${toDo.size}", stringResource(Res.string.race_runs_left)),
            if (meters > 0) StatValue(RecoveryFormat.grouped((meters / if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM).roundToInt()), stringResource(if (units == UnitSystem.IMPERIAL) Res.string.profile_miles else Res.string.profile_kilometres)) else null,
        ),
    )
}

/** The race on Home: how long until then, and how far along the way to it. */
@Composable
internal fun RaceCard(p: PlanSummary, today: LocalDate, onClick: () -> Unit) {
    val race = p.raceDate ?: return
    FitCard(Modifier.testTag(TestTags.HOME_RACE), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(TrainingFormat.goal(p.goal).resolve(), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge)
            Text(daysToGo(today.daysUntil(race)), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        FitBar(Race.progress(p, today), Modifier.padding(top = 14.dp), color = FitColors.Accent)
        Race.tip(today.daysUntil(race), p.goal)?.let { Text(stringResource(it), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge) }
    }
}
