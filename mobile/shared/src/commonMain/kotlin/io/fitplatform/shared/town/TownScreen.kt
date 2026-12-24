package io.fitplatform.shared.town

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.GarminSendingViewModel
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.home.HomeNews
import io.fitplatform.shared.home.HomeViewModel
import io.fitplatform.shared.home.WeekDone
import io.fitplatform.shared.home.WeekDoneCard
import io.fitplatform.shared.home.YearReadyCard
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.trialLastDay
import io.fitplatform.shared.profile.GarminStatus
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankCard
import io.fitplatform.shared.rank.SeasonCard
import io.fitplatform.shared.rank.WeekOverCard
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.best_now
import io.fitplatform.shared.resources.home_afternoon
import io.fitplatform.shared.resources.home_evening
import io.fitplatform.shared.resources.home_morning
import io.fitplatform.shared.resources.home_night
import io.fitplatform.shared.resources.home_offline
import io.fitplatform.shared.resources.home_outside
import io.fitplatform.shared.resources.plus_gift_home
import io.fitplatform.shared.resources.plus_trial_cancel
import io.fitplatform.shared.resources.plus_trial_ends
import io.fitplatform.shared.resources.plus_unlock
import io.fitplatform.shared.resources.record_waiting
import io.fitplatform.shared.resources.streets_line
import io.fitplatform.shared.resources.streets_looking_text
import io.fitplatform.shared.resources.streets_looking_title
import io.fitplatform.shared.resources.streets_none_text
import io.fitplatform.shared.resources.streets_none_title
import io.fitplatform.shared.resources.streets_play
import io.fitplatform.shared.resources.streets_title
import io.fitplatform.shared.resources.town_best_time
import io.fitplatform.shared.resources.town_hold
import io.fitplatform.shared.resources.town_hold_plus
import io.fitplatform.shared.resources.town_loose
import io.fitplatform.shared.resources.town_open_map
import io.fitplatform.shared.resources.town_play_line
import io.fitplatform.shared.sky.BestTime
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.sky.clock
import io.fitplatform.shared.trophies.NewTrophyCard
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The first page: your town in the evening with the streets about to go, and under it today's run, past them. */
@Composable
internal fun TownScreen(
    onOpenMap: () -> Unit,
    onOpenStreet: (String) -> Unit,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onNewPlan: () -> Unit,
    onRecord: () -> Unit,
    onOpenPlanTab: () -> Unit,
    onOpenSeason: (LocalDate) -> Unit,
    onOpenWeek: (LocalDate) -> Unit,
    onOpenRank: () -> Unit,
    onOpenTrophies: () -> Unit,
    onWatchYear: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onSetUpWatch: () -> Unit,
) {
    val vm = koinViewModel<TownViewModel>()
    val t by vm.state.collectAsStateWithLifecycle()
    val days = koinViewModel<HomeViewModel>()
    val s by days.state.collectAsStateWithLifecycle()
    val profile by days.profile.collectAsStateWithLifecycle()
    val sending = koinViewModel<GarminSendingViewModel>()
    val garmin by sending.state.collectAsStateWithLifecycle()
    val recording by koinInject<RunRecorder>().state.collectAsStateWithLifecycle()
    val news = koinInject<HomeNews>()
    val message by news.message.collectAsStateWithLifecycle()
    val plusBook = koinInject<PlusBook>()
    val plus by plusBook.state.collectAsStateWithLifecycle()
    val gift by plusBook.gift.collectAsStateWithLifecycle()
    val locked by plusBook.locked.collectAsStateWithLifecycle()
    val seasonOver by days.seasonOver.collectAsStateWithLifecycle()
    val weekOver by days.weekOver.collectAsStateWithLifecycle()
    val yearReady by days.yearReady.collectAsStateWithLifecycle()
    val climbed by days.climbed.collectAsStateWithLifecycle()
    val newTrophies by days.newTrophies.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        days.refresh()
        vm.look()
        onPauseOrDispose { }
    }
    val zone = remember(profile?.timezone) { zoneOf(profile) }
    val tonight = remember(s, t.usualM) { Tonight.of(s, t.usualM) }
    LaunchedEffect(tonight) { if (tonight != Tonight.Unknown) vm.want((tonight as? Tonight.Loop)?.meters) }

    val sky = koinInject<SkyModel>()
    val outside by sky.temperature.collectAsStateWithLifecycle()
    val forecast by sky.forecast.collectAsStateWithLifecycle()
    val usualHour by sky.usualHour.collectAsStateWithLifecycle()
    val halfHour = rememberHalfHour()
    val running = s.toDo?.takeIf { it.definition.sport == Sport.RUNNING }
    val best = remember(forecast, usualHour, s.today, halfHour, running?.id, running?.estimate) {
        running?.let { BestTime.of(forecast, s.today, ServerClock.now(), TimeZone.currentSystemDefault(), it.estimate.durationSeconds, usualHour) }?.let { it.hours[it.best] }
    }
    val hint = s.recovery?.let { RecoveryFormat.hint(it, s.today) }?.resolve()
        ?: best?.let { h -> stringResource(Res.string.town_best_time, if (h.at <= ServerClock.now()) stringResource(Res.string.best_now) else h.clock(), BestTime.words(h, s.units).resolve()) }

    val now = dayPart(s.today, halfHour / 2, outside, s.units).resolve()
    val town = t.town
    val shape = t.shape
    val loop = t.loop as? LoopNow.Found
    // Which signs hang depends on what the loop saves: until that is known, only the first.
    val settled = t.told && t.loop != LoopNow.Looking
    val loose = town?.territory?.loose.orEmpty()
    val signs = remember(loose, loop, settled) { if (settled) Signs.pick(loose, loop?.route?.saves.orEmpty()) else loose.take(1) }
    FitPage(
        picture = true, words = true, handle = false,
        top = {
            if (shape != null && town != null) TownTop(shape, signs, loop?.line, settled, onOpenStreet, onOpenMap) { Held(town, s.units) }
            else DarkTownTop(looking = town?.status == StreetsStatus.LOOKING) {
                when {
                    town?.status == StreetsStatus.LOOKING -> SkyWords(stringResource(Res.string.streets_looking_title), stringResource(Res.string.streets_looking_text))
                    town != null -> SkyWords(stringResource(Res.string.streets_none_title), stringResource(Res.string.streets_none_text))
                    t.error != null -> SkyWords(stringResource(Res.string.streets_title), t.error)
                }
            }
        },
        bar = {
            Text(now, Modifier.weight(1f).padding(start = 6.dp).testTag(TestTags.SCREEN_TITLE), style = MaterialTheme.typography.titleMedium, color = FitColors.OnSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (shape != null) RoundButton(FitIcons.Expand, stringResource(Res.string.town_open_map), onOpenMap)
        },
    ) {
        messagePart(s.message, s.messageIsError, days::dismissMessage)
        message?.let { messagePart(UiText.Plain(it.text), false, news::close, key = "news") }
        gift?.let { messagePart(uiText(Res.string.plus_gift_home, it), false, plusBook::giftSeen, key = "gift") }
        garmin.error?.let { messagePart(UiText.Plain(it), true, sending::dismissError, key = "garmin-error") }
        plus?.trialLastDay(ServerClock.now(), zone)?.let { day ->
            part(key = "trial") {
                FitCard(Modifier.padding(bottom = 14.dp).testTag(TestTags.HOME_TRIAL), onClick = plusBook::open) {
                    Text(stringResource(Res.string.plus_trial_ends, Dates.dayMonth(day).resolve()), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.plus_trial_cancel), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                }
            }
        }
        if (!recording.active && recording.waiting > 0) part(key = "waiting") { SmallNote(pluralStringResource(Res.plurals.record_waiting, recording.waiting, recording.waiting), Modifier.padding(bottom = 14.dp)) }
        if (tonight == Tonight.Unknown) {
            loadingPart()
            return@FitPage
        }
        part(key = "today") {
            TodayCard(tonight, t.loop, s, hint, onOpenWorkout, onOpenActivity) {
                // The recording has its own strip; nothing else can start next to it.
                if (!recording.active) TodayActions(
                    tonight, t.loop, s, garmin,
                    onLoop = { vm.runLoop(); onRecord() }, onRun = { vm.justRun(); onRecord() }, onNewPlan = onNewPlan, onOpenWorkout = onOpenWorkout,
                    onSend = { sending.workout(it.id, true) }, onSetUpWatch = onSetUpWatch, onRetry = days::refresh,
                )
            }
            AlsoToday(s, onOpenWorkout, onOpenActivity)
        }
        // One piece of news at a time, the next once this one was opened.
        val weekDone = WeekDone.of(s.lastWeek, s.currentPlan, s.today)
        val latest = Latest.of(
            Latest.SEASON.takeIf { seasonOver != null }, Latest.WEEK_OVER.takeIf { weekOver != null }, Latest.WEEK_DONE.takeIf { weekDone != null },
            Latest.YEAR.takeIf { yearReady != null }, Latest.RANK.takeIf { climbed != null }, Latest.TROPHIES.takeIf { newTrophies.isNotEmpty() },
        )
        if (latest != null) part(key = "latest", top = CARD_GAP) {
            when (latest) {
                Latest.SEASON -> seasonOver?.let { o -> SeasonCard(o) { onOpenSeason(o.season.start) } }
                Latest.WEEK_OVER -> weekOver?.let { w -> WeekOverCard(w, s.units) { onOpenWeek(w.monday) } }
                Latest.WEEK_DONE -> weekDone?.let { WeekDoneCard(it, s.today, s.units, withTip = true, onOpenPlanTab) }
                Latest.YEAR -> yearReady?.let { y -> YearReadyCard(y, s.units) { days.openYear(y.year); onWatchYear(y.year) } }
                Latest.RANK -> climbed?.let { RankCard(it, onOpenRank, fresh = true) }
                Latest.TROPHIES -> NewTrophyCard(newTrophies, s.units, onOpenTrophies)
            }
        }
        if (town?.territory?.sharing == false && shape != null) part(key = "play", top = CARD_GAP) {
            RowsCard(listOf { FitRow(stringResource(Res.string.streets_play), remark = stringResource(Res.string.town_play_line), onClick = onOpenMap) })
        }
        if (locked && town?.territory == null && shape != null) part(key = "plus", top = CARD_GAP) {
            RowsCard(listOf { FitRow(stringResource(Res.string.town_hold_plus), Modifier.testTag(TestTags.TOWN_PLUS), remark = stringResource(Res.string.plus_unlock), icon = FitIcons.Lock, onClick = plusBook::open) })
        }
        part(key = "notes", top = CARD_GAP) {
            val watch = s.garmin
            if (GarminStatus.needsAttention(watch)) FitRow("Garmin", remark = GarminStatus.home(watch, zone, s.today).resolve(), icon = FitIcons.Watch, onClick = onOpenSettings)
            if (s.offline) SmallNote(stringResource(Res.string.home_offline))
        }
    }
}

/** "You hold 23 streets", and how many of them are about to go. */
@Composable
private fun Held(t: TownStreetsDto, units: UnitSystem) {
    val held = t.territory?.streets ?: 0
    val loose = t.territory?.loose.orEmpty().size
    if (held > 0) SkyWords(pluralStringResource(Res.plurals.town_hold, held, held), if (loose > 0) pluralStringResource(Res.plurals.town_loose, loose, loose) else null)
    else SkyWords(
        t.town ?: stringResource(Res.string.streets_title),
        if (t.streets > 0) stringResource(Res.string.streets_line, t.streetsRan, t.streets, ActivityFormat.distanceNumber(t.ranM.toDouble(), units).resolve(), ActivityFormat.distanceShort(t.totalM.toDouble(), units).resolve()) else null,
    )
}

@Suppress("UnusedReceiverParameter")
@Composable
internal fun SkyWords(title: String, line: String?) {
    Text(title, Modifier.semantics { heading() }, style = headlineFor(title))
    if (line != null) SkyLineText(line)
}

private fun zoneOf(p: Profile?) = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()

/** The half hours of the phone's clock since midnight, kept up while the page shows. */
@Composable
private fun rememberHalfHour(): Int {
    fun half() = ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).let { it.hour * 2 + it.minute / 30 }
    val now by produceState(half()) {
        while (true) {
            delay(60_000L)
            value = half()
        }
    }
    return now
}

/** "Tuesday afternoon, 6°", or without the temperature while it isn't known. */
internal fun dayPart(today: LocalDate, hour: Int, celsius: Double?, units: UnitSystem): UiText {
    val part = when (hour) {
        in 5..11 -> Res.string.home_morning
        in 12..16 -> Res.string.home_afternoon
        in 17..21 -> Res.string.home_evening
        else -> Res.string.home_night
    }
    val words = uiText(part, TrainingFormat.dayName(today.dayOfWeek))
    if (celsius == null) return words
    val degrees = if (units == UnitSystem.IMPERIAL) celsius * 9 / 5 + 32 else celsius
    return uiText(Res.string.home_outside, words, degrees.roundToInt().toString())
}

/** Between the page's cards. */
internal val CARD_GAP = 12.dp

/** What the first page can have to tell, the most fleeting first: only one at a time, so it stays about today. */
internal enum class Latest {
    SEASON, WEEK_OVER, WEEK_DONE, YEAR, RANK, TROPHIES;

    companion object {
        fun of(vararg waiting: Latest?): Latest? = waiting.filterNotNull().minOrNull()
    }
}
