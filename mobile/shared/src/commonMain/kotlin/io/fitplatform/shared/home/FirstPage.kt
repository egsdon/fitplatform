package io.fitplatform.shared.home

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.trialLastDay
import io.fitplatform.shared.profile.GarminStatus
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.WeekOverCard
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.best_now
import io.fitplatform.shared.resources.plus_gift_home
import io.fitplatform.shared.resources.plus_trial_cancel
import io.fitplatform.shared.resources.plus_trial_ends
import io.fitplatform.shared.resources.record_waiting
import io.fitplatform.shared.resources.town_best_time
import io.fitplatform.shared.sky.BestTime
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.sky.clock
import io.fitplatform.shared.town.CARD_GAP
import io.fitplatform.shared.town.Latest
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Whether the app opens on Plan: while a plan runs, and as long as this phone doesn't know. Without one it opens on the town. */
internal suspend fun opensOnPlan(training: TrainingRepository, today: LocalDate): Boolean {
    // Also after weeks away: what was kept of them still tells whether a plan runs.
    val saved = training.cachedCalendar(today.minus(DatePeriod(days = 28)), today) ?: return true
    return saved.currentPlan?.let { it.endDate >= today } == true
}

/** What the page the app opens on says before anything else: a word to everyone, Plus given or running out, runs still to be sent, Garmin asking for something. */
@Composable
internal fun firstWords(s: HomeState, onOpenSettings: () -> Unit): LazyListScope.() -> Unit {
    val news = koinInject<HomeNews>()
    val message by news.message.collectAsStateWithLifecycle()
    val plusBook = koinInject<PlusBook>()
    val plus by plusBook.state.collectAsStateWithLifecycle()
    val gift by plusBook.gift.collectAsStateWithLifecycle()
    val recording by koinInject<RunRecorder>().state.collectAsStateWithLifecycle()
    val zone = remember { TimeZone.currentSystemDefault() }
    return {
        message?.let { messagePart(UiText.Plain(it.text), false, news::close, key = "news") }
        gift?.let { messagePart(uiText(Res.string.plus_gift_home, it), false, plusBook::giftSeen, key = "gift") }
        plus?.trialLastDay(ServerClock.now(), zone)?.let { day ->
            part(key = "trial") {
                FitCard(Modifier.padding(bottom = 14.dp).testTag(TestTags.HOME_TRIAL), onClick = plusBook::open) {
                    Text(stringResource(Res.string.plus_trial_ends, Dates.dayMonth(day).resolve()), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.plus_trial_cancel), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                }
            }
        }
        if (!recording.active && recording.waiting > 0) part(key = "waiting") { SmallNote(pluralStringResource(Res.plurals.record_waiting, recording.waiting, recording.waiting), Modifier.padding(bottom = 14.dp)) }
        if (GarminStatus.needsAttention(s.garmin)) part(key = "garmin") {
            FitRow("Garmin", Modifier.padding(bottom = 8.dp), remark = GarminStatus.home(s.garmin, zone, s.today).resolve(), icon = FitIcons.Watch, onClick = onOpenSettings)
        }
    }
}

/** What there is to look back on: last week, or the year's video. One at a time, the next once this one was opened. */
@Composable
internal fun lookingBack(days: HomeViewModel, s: HomeState, weekDone: WeekDone?, onOpenWeek: (LocalDate) -> Unit, onLastWeek: () -> Unit, onWatchYear: (Int) -> Unit): LazyListScope.() -> Unit {
    val weekOver by days.weekOver.collectAsStateWithLifecycle()
    val yearReady by days.yearReady.collectAsStateWithLifecycle()
    return {
        val latest = Latest.of(Latest.WEEK_OVER.takeIf { weekOver != null }, Latest.WEEK_DONE.takeIf { weekDone != null }, Latest.YEAR.takeIf { yearReady != null })
        if (latest != null) part(key = "latest", top = CARD_GAP) {
            when (latest) {
                Latest.WEEK_OVER -> weekOver?.let { w -> WeekOverCard(w, s.units) { onOpenWeek(w.monday) } }
                Latest.WEEK_DONE -> weekDone?.let { WeekDoneCard(it, s.today, s.units, withTip = true, onLastWeek) }
                Latest.YEAR -> yearReady?.let { y -> YearReadyCard(y, s.units) { days.openYear(y.year); onWatchYear(y.year) } }
                else -> Unit
            }
        }
    }
}

/** What to know before today's run: a rough night, or else the best hour for [toDo]. */
@Composable
internal fun todayHint(s: HomeState, toDo: PlannedWorkout?): String? {
    val sky = koinInject<SkyModel>()
    val forecast by sky.forecast.collectAsStateWithLifecycle()
    val usualHour by sky.usualHour.collectAsStateWithLifecycle()
    val halfHour = rememberHalfHour()
    val running = toDo?.takeIf { it.definition.sport == Sport.RUNNING }
    val best = remember(forecast, usualHour, s.today, halfHour, running?.id, running?.estimate) {
        running?.let { BestTime.of(forecast, s.today, ServerClock.now(), TimeZone.currentSystemDefault(), it.estimate.durationSeconds, usualHour) }?.let { it.hours[it.best] }
    }
    return s.recovery?.let { RecoveryFormat.hint(it, s.today) }?.resolve()
        ?: best?.let { h -> stringResource(Res.string.town_best_time, if (h.at <= ServerClock.now()) stringResource(Res.string.best_now) else h.clock(), BestTime.words(h, s.units).resolve()) }
}

/** The half hours of the phone's clock since midnight, kept up while the page shows. */
@Composable
internal fun rememberHalfHour(): Int {
    fun half() = ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).let { it.hour * 2 + it.minute / 30 }
    val now by produceState(half()) {
        while (true) {
            delay(60_000L)
            value = half()
        }
    }
    return now
}
