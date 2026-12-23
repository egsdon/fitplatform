package io.fitplatform.shared.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.layout.Layout
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.rank.Birthday
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.AdviceViewModel
import io.fitplatform.shared.calendar.GarminSendingState
import io.fitplatform.shared.calendar.GarminSendingViewModel
import io.fitplatform.shared.calendar.RaceCard
import io.fitplatform.shared.calendar.SentToGarmin
import io.fitplatform.shared.calendar.adviceParts
import io.fitplatform.shared.calendar.raceAhead
import io.fitplatform.shared.calendar.title
import io.fitplatform.shared.friends.CheerSheet
import io.fitplatform.shared.friends.DuelCard
import io.fitplatform.shared.friends.FriendsViewModel
import io.fitplatform.shared.friends.KeepLooking
import io.fitplatform.shared.journey.JourneyCard
import io.fitplatform.shared.journey.JourneyViewModel
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.trialLastDay
import io.fitplatform.shared.profile.AvatarButton
import io.fitplatform.shared.progress.RecoveryFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.rank.RankCard
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.rank.SeasonCard
import io.fitplatform.shared.rank.WeekOverCard
import io.fitplatform.shared.record.RecordSports
import io.fitplatform.shared.record.RecordingCard
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.resources.calendar_plan_starts
import io.fitplatform.shared.resources.climb_catch
import io.fitplatform.shared.resources.climb_cheer
import io.fitplatform.shared.resources.climb_days
import io.fitplatform.shared.resources.climb_enough
import io.fitplatform.shared.resources.climb_lead
import io.fitplatform.shared.resources.climb_level
import io.fitplatform.shared.resources.climb_new_week
import io.fitplatform.shared.resources.days_to_go
import io.fitplatform.shared.resources.garmin_send
import io.fitplatform.shared.resources.garmin_sent
import io.fitplatform.shared.resources.home_afternoon
import io.fitplatform.shared.resources.home_evening
import io.fitplatform.shared.resources.home_first_run
import io.fitplatform.shared.resources.home_morning
import io.fitplatform.shared.resources.home_night
import io.fitplatform.shared.resources.home_nothing_today_title
import io.fitplatform.shared.resources.home_outside
import io.fitplatform.shared.resources.home_rest_day_title
import io.fitplatform.shared.resources.home_start_run
import io.fitplatform.shared.resources.plus_gift_home
import io.fitplatform.shared.resources.plus_trial_cancel
import io.fitplatform.shared.resources.plus_trial_ends
import androidx.compose.ui.text.style.TextOverflow
import io.fitplatform.shared.activities.ActivityTile
import io.fitplatform.shared.resources.record_waiting
import io.fitplatform.shared.resources.tab_me
import io.fitplatform.shared.sky.BestTime
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.trophies.NewTrophyCard
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Profile
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WeekCircles
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.matchedActivities
import io.fitplatform.shared.calendar.thisWeekWords
import io.fitplatform.shared.calendar.isStrength
import io.fitplatform.shared.calendar.workoutLine
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.profile.GarminStatus
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.calendar_not_saved_week
import io.fitplatform.shared.resources.calendar_run_may_match
import io.fitplatform.shared.resources.calendar_this_week
import io.fitplatform.shared.resources.home_last_run
import io.fitplatform.shared.resources.home_make_plan
import io.fitplatform.shared.resources.home_next_run
import io.fitplatform.shared.resources.home_no_plan_text
import io.fitplatform.shared.resources.home_no_plan_title
import io.fitplatform.shared.resources.home_offline
import io.fitplatform.shared.resources.home_tomorrow
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Home: how you stand against your friends, today's workout or run, how your body is doing, the last run, and how the week stands. */
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPlanTab: () -> Unit,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onNewPlan: () -> Unit,
    onOpenTrophies: () -> Unit = {},
    onOpenRace: (String) -> Unit = {},
    onOpenJourney: () -> Unit = {},
    onSetUpWatch: () -> Unit = {},
    onWatchYear: (Int) -> Unit = {},
    onRecord: () -> Unit = {},
    onOpenFriends: () -> Unit = {},
    onOpenRank: () -> Unit = {},
    onOpenSeason: (LocalDate) -> Unit = {},
    onOpenWeek: (LocalDate) -> Unit = {},
) {
    val recording by koinInject<RunRecorder>().state.collectAsStateWithLifecycle()
    val vm = koinViewModel<HomeViewModel>()
    val sending = koinViewModel<GarminSendingViewModel>()
    val garmin by sending.state.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val easyCards = koinInject<EasyCardBook>()
    val turned by easyCards.turned.collectAsStateWithLifecycle()
    val climbed by vm.climbed.collectAsStateWithLifecycle()
    val newTrophies by vm.newTrophies.collectAsStateWithLifecycle()
    val yearReady by vm.yearReady.collectAsStateWithLifecycle()
    val journeys = koinViewModel<JourneyViewModel>()
    val journey by journeys.state.collectAsStateWithLifecycle()
    val friends = koinViewModel<FriendsViewModel>()
    val together by friends.state.collectAsStateWithLifecycle()
    val rival = together.friends?.rival
    KeepLooking(friends, always = false)
    val news = koinInject<HomeNews>()
    val message by news.message.collectAsStateWithLifecycle()
    val plusBook = koinInject<PlusBook>()
    val plus by plusBook.state.collectAsStateWithLifecycle()
    val gift by plusBook.gift.collectAsStateWithLifecycle()
    val seasonOver by vm.seasonOver.collectAsStateWithLifecycle()
    val weekOver by vm.weekOver.collectAsStateWithLifecycle()
    val rank by vm.rank.collectAsStateWithLifecycle()
    // Until it is known whether there are friends, nothing: the other hill would show for a moment.
    val climb = remember(together.friends, together.error, rank) {
        val known = together.friends
        known?.let(Climb::of) ?: if (known != null || together.error != null) rank?.let(Climb::of) else null
    }
    val gone = remember { Animatable(0f) }
    LaunchedEffect(climb?.you) {
        val to = climb?.you ?: return@LaunchedEffect
        // Up the hill after a run; on opening the app you are simply there.
        if (gone.value == 0f) gone.snapTo(to) else gone.animateTo(to, tween(1200, easing = FastOutSlowInEasing))
    }
    val out = together.friends?.live.orEmpty().firstOrNull { it.cheersLeft > 0 }
    var cheering by remember { mutableStateOf<LiveRunDto?>(null) }
    cheering?.let { run -> CheerSheet(run, friends::shout) { cheering = null } }
    val advisor = koinViewModel<AdviceViewModel>()
    val adviceState by advisor.state.collectAsStateWithLifecycle()
    val advice = adviceState.news.advice
    // Last night's sleep and a run just done arrive after the page opens: ask again with each.
    LaunchedEffect(s.progress, s.week) { advisor.refresh() }
    LaunchedEffect(adviceState.changed) { if (adviceState.changed > 0) vm.refresh() }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        journeys.refresh()
        friends.refresh()
        onPauseOrDispose { }
    }
    val zone = remember(profile?.timezone) { zoneOf(profile) }

    // An earlier day's run has a card of its own; today's is in the card about today.
    val lastRun = s.lastRun?.let { it to ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date }?.takeIf { it.second != s.today }
    val cards = remember(s.progress, s.today, profile) { s.progress?.let { Insights.of(it, s.today, profile) }.orEmpty() }
    val skyModel = koinInject<SkyModel>()
    val outside by skyModel.temperature.collectAsStateWithLifecycle()
    val forecast by skyModel.forecast.collectAsStateWithLifecycle()
    val usualHour by skyModel.usualHour.collectAsStateWithLifecycle()
    // Worked out again as the hours go by, not with every look at another hour's sky.
    val halfHour = rememberHalfHour()
    val running = s.toDo?.takeIf { it.definition.sport == Sport.RUNNING }
    val runHours = remember(forecast, usualHour, s.today, halfHour, running?.id, running?.estimate) {
        running?.let { BestTime.of(forecast, s.today, ServerClock.now(), TimeZone.currentSystemDefault(), it.estimate.durationSeconds, usualHour) }
    }
    val now = dayPart(s.today, halfHour / 2, outside, s.units).resolve()
    val today = if (s.loaded) todayOn(s, onOpenWorkout, onOpenActivity) else null
    FitPage(
        sky = true,
        top = {
            SkyTop(
                Modifier.testTag(TestTags.HOME_CLIMB), ClimbHills, room = ClimbRoom, height = heroHeight(0.48f),
                lines = remember(climb) { climb.lines() }, dots = remember(climb) { climb.dots() }, gone = { gone.value }, ground = { climb?.let { ClimbNames(it, out) { run -> cheering = run } } },
            ) {
                if (climb != null) {
                    val alone = climb.goal is ClimbGoal.ToRank || climb.goal is ClimbGoal.Top
                    val title = climbTitle(climb.goal)
                    Column(Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, role = Role.Button, onClick = if (alone) onOpenRank else onOpenFriends)) {
                        Text(title, Modifier.semantics { heading() }, style = headlineFor(title))
                        climbLine(climb.goal, s)?.let { SkyLineText(it) }
                    }
                    out?.let { run ->
                        Text(
                            stringResource(Res.string.climb_cheer, run.name),
                            Modifier.testTag(TestTags.HOME_CHEER).clickable(interactionSource = null, indication = null, role = Role.Button) { cheering = run }.heightIn(min = 48.dp).wrapContentHeight(),
                            style = MaterialTheme.typography.titleMedium, color = FitColors.Accent,
                        )
                    }
                }
            }
        },
        bar = {
            Text(now, Modifier.weight(1f).padding(start = 6.dp).testTag(TestTags.SCREEN_TITLE), style = MaterialTheme.typography.titleMedium, color = FitColors.OnSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
            profile?.let { AvatarButton(it.displayName, stringResource(Res.string.tab_me), onOpenProfile, Modifier.testTag(TestTags.HOME_PROFILE)) }
        },
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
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
        garmin.error?.let { messagePart(UiText.Plain(it), true, sending::dismissError, key = "garmin-error") }
        profile?.let { p ->
            if (p.birthDate?.let { Birthday.on(it, s.today) } == true) part(key = "birthday") { BirthdayCard(p.displayName, together.friends?.wishes.orEmpty(), Modifier.padding(bottom = 14.dp)) }
        }
        together.friends?.runners.orEmpty().filter { it.birthday && !it.you }.forEach { f ->
            part(key = "birthday-${f.id}") { FriendBirthdayCard(f, together.busy, Modifier.padding(bottom = 14.dp)) { friends.wish(f) } }
        }
        seasonOver?.let { o -> part(key = "season") { SeasonCard(o, Modifier.padding(bottom = 14.dp)) { onOpenSeason(o.season.start) } } }
        weekOver?.let { w -> part(key = "week-over") { WeekOverCard(w, s.units, Modifier.padding(bottom = 14.dp)) { onOpenWeek(w.monday) } } }
        if (recording.active) part(key = "recording") { Box(Modifier.padding(bottom = 14.dp)) { RecordingCard(recording, s.units, onRecord) } }
        else if (recording.waiting > 0) part(key = "recording") { SmallNote(pluralStringResource(Res.plurals.record_waiting, recording.waiting, recording.waiting), Modifier.padding(bottom = 14.dp)) }
        if (!s.loaded) {
            loadingPart()
            return@FitPage
        }
        val week = s.week?.takeIf { w -> s.currentPlan?.let { it.startDate <= w.days.last().date } == true || w.days.any { it.workouts.isNotEmpty() || it.activities.isNotEmpty() } }
        adviceParts(adviceState, s.today, s.units, advisor)
        part(key = "today") {
            if (today != null) TodayCard(today) { TodayActions(
                s, onOpenWorkout, onNewPlan, garmin, onSend = { sending.workout(it.id, true) }, onSetUpWatch = onSetUpWatch, onRecord = onRecord, onRetry = vm::refresh,
                // The suggestion says it already, with something to do about it; and its button is the page's main one.
                hint = s.recovery?.takeIf { advice == null }?.let { RecoveryFormat.hint(it, s.today) }, quiet = advice != null,
            ) }
            AlsoToday(s, onOpenWorkout, onOpenActivity)
        }
        rival?.let { part(key = "duel", top = CARD_GAP) { DuelCard(it, onOpenFriends) } }
        EasyCard.of(s)?.let { card -> part(key = "easy-card", top = CARD_GAP) { EasyDayCard(card, turned == s.today) { easyCards.turn(s.today) } } }
        yearReady?.let { y ->
            part(key = "year-ready", top = CARD_GAP) { YearReadyCard(y, s.units) { vm.openYear(y.year); onWatchYear(y.year) } }
        }
        WeekDone.of(s.lastWeek, s.currentPlan, s.today)?.let { w ->
            // What to change is said by the suggestion, when there is one.
            part(key = "week-done", top = CARD_GAP) { WeekDoneCard(w, s.today, s.units, withTip = advice == null, onOpenPlanTab) }
        }
        val first = s.firstWeek?.takeIf { it.startsOn != s.week?.startsOn }
        if (first != null) part(key = "first-week", top = CARD_GAP) { FirstWeekCard(first, s.today, s.units, onOpenPlanTab) }
        if (runHours != null) {
            part(key = "best-time", top = CARD_GAP) { BestTimeCard(runHours, s.units, skyModel::peek) }
        }
        val progress = s.progress
        if (progress != null && cards.isNotEmpty()) {
            part(key = "insights", top = CARD_GAP) { InsightGrid(progress, cards) }
        }
        climbed?.let { part(key = "rank", top = CARD_GAP) { RankCard(it, onOpenRank, fresh = true) } }
        if (newTrophies.isNotEmpty()) {
            part(key = "trophy", top = CARD_GAP) { NewTrophyCard(newTrophies, s.units, onOpenTrophies) }
        }
        lastRun?.let { (run, day) ->
            part(key = "last-run", top = CARD_GAP) { LastRunCard(run, day, s.today, s.units) { onOpenActivity(run.id) } }
        }
        s.currentPlan?.takeIf { it.raceAhead(s.today) }?.let { p ->
            part(key = "race", top = CARD_GAP) { RaceCard(p, s.today) { onOpenRace(p.id) } }
        }
        journey.current?.let { j -> part(key = "journey", top = CARD_GAP) { JourneyCard(j, s.units, onOpenJourney) } }
        if (week != null) {
            part(key = "week", top = CARD_GAP) {
                val (done, remark) = thisWeekWords(week, s.today, s.units)
                val next = s.next
                FitCard(Modifier.testTag(TestTags.HOME_WEEK), onClick = onOpenPlanTab) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(Res.string.calendar_this_week), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        if (done != null) Text(done.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        if (remark != null) Text(remark.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1)
                    }
                    Spacer(Modifier.height(14.dp))
                    WeekCircles(week, s.today, s.units)
                    if (next != null) {
                        RowLine(Modifier.padding(top = 14.dp))
                        NextRow(next, s) { onOpenWorkout(next.id) }
                    }
                }
            }
        }
        part(key = "notes", top = CARD_GAP) {
            val garmin = s.garmin
            if (GarminStatus.needsAttention(garmin)) {
                FitRow("Garmin", remark = GarminStatus.home(garmin, zone, s.today).resolve(), icon = FitIcons.Watch, onClick = onOpenSettings)
            }
            if (s.offline) SmallNote(stringResource(Res.string.home_offline))
        }
    }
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

/** Between the page's cards. */
private val CARD_GAP = 12.dp

/** The last run, small: its route on a tile, its name, and how far and fast. "Last run: Saturday". */
@Composable
private fun LastRunCard(run: ActivitySummary, day: LocalDate, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
    FitCard(Modifier.testTag(TestTags.HOME_LAST_RUN), onClick = onClick, padding = PaddingValues(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ActivityTile(run)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_last_run, Dates.dayWords(day, today).resolve()), style = MaterialTheme.typography.labelLarge, color = FitColors.Muted, maxLines = 1)
                Text(run.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ActivityFormat.lineWithSize(run, units).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

@Composable
private fun climbTitle(goal: ClimbGoal): String = when (goal) {
    is ClimbGoal.Catch -> pluralStringResource(Res.plurals.climb_catch, goal.points, RecoveryFormat.grouped(goal.points), goal.name)
    is ClimbGoal.Lead -> pluralStringResource(Res.plurals.climb_lead, goal.points, RecoveryFormat.grouped(goal.points))
    is ClimbGoal.Level -> stringResource(Res.string.climb_level, goal.name)
    ClimbGoal.NewWeek -> stringResource(Res.string.climb_new_week)
    is ClimbGoal.ToRank -> pluralStringResource(Res.plurals.climb_catch, goal.points, RecoveryFormat.grouped(goal.points), RankWords.name(goal.rank).resolve())
    is ClimbGoal.Top -> RankWords.name(goal.rank).resolve()
}

/** Whether today's run is enough, which a point a minute says, and how long the week still goes. */
@Composable
private fun climbLine(goal: ClimbGoal, s: HomeState): String? {
    val gap = when (goal) {
        is ClimbGoal.Catch -> goal.points + 1
        is ClimbGoal.ToRank -> goal.points
        else -> null
    }
    val minutes = s.toDo?.takeIf { it.definition.sport == Sport.RUNNING }?.estimate?.durationSeconds?.let { it / 60 } ?: 0
    val enough = if (gap != null && minutes >= gap) stringResource(Res.string.climb_enough) else null
    val left = if (goal is ClimbGoal.ToRank || goal is ClimbGoal.Top) null else (8 - s.today.dayOfWeek.isoDayNumber).let { pluralStringResource(Res.plurals.climb_days, it, it) }
    return listOfNotNull(enough, left).joinToString(" ").ifEmpty { null }
}

/** Today in letters to read at a glance, and what to do about it. */
@Composable
private fun TodayCard(today: OnToday, actions: @Composable () -> Unit) = FitCard(Modifier.testTag(TestTags.HOME_TODAY)) {
    val open = today.open
    val tap = if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier
    Column(Modifier.fillMaxWidth().then(tap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(today.title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            if (today.size != null) Text(today.size, Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        }
        if (today.line != null) Text(today.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
    // The space above belongs to what there is to do: none without it.
    Layout(actions) { measurables, constraints ->
        val placed = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val high = placed.sumOf { it.height }
        layout(constraints.maxWidth, if (high == 0) 0 else high + 14.dp.roundToPx()) {
            var y = 14.dp.roundToPx()
            placed.forEach { it.place(0, y); y += it.height }
        }
    }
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

/** What today is about: its name, a line about it, and the page it leads to. */
private class OnToday(val title: String, val line: String?, val size: String? = null, val open: (() -> Unit)? = null)

private val HomeState.toDo: PlannedWorkout? get() = todayDay?.workouts.orEmpty().firstOrNull { TrainingFormat.state(it, today) == WorkoutState.PLANNED }
private val HomeState.done: PlannedWorkout? get() = todayDay?.workouts.orEmpty().firstOrNull { TrainingFormat.state(it, today) == WorkoutState.DONE }

/** Today's runs that no workout asked for. */
private val HomeState.runs: List<ActivitySummary> get() = week.matchedActivities().let { matched -> todayDay?.activities.orEmpty().filter { it.id !in matched } }

@Composable
private fun todayOn(s: HomeState, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit): OnToday {
    val toDo = s.toDo
    val done = s.done
    val run = s.runs.firstOrNull()
    val next = s.next?.let { nextWords(it, s) }
    val start = s.currentPlan?.startDate?.takeIf { it > s.today }
    return when {
        toDo != null -> OnToday(
            toDo.title.resolve(), WorkoutWords.besideSize(toDo, s.units)?.resolve()?.replaceFirstChar { it.uppercase() },
            size = WorkoutWords.size(toDo, s.units)?.resolve(),
        ) { onOpenWorkout(toDo.id) }
        done != null -> OnToday(done.title.resolve(), workoutLine(done, s.units).resolve()) { onOpenWorkout(done.id) }
        run != null -> OnToday(run.name, ActivityFormat.lineWithSize(run, s.units).resolve()) { onOpenActivity(run.id) }
        start != null -> OnToday(pluralStringResource(Res.plurals.days_to_go, s.today.daysUntil(start), s.today.daysUntil(start)), stringResource(Res.string.calendar_plan_starts, Dates.dayMonthLong(start, s.today.year).resolve()))
        s.week == null -> OnToday(stringResource(Res.string.calendar_not_saved_title), stringResource(Res.string.calendar_not_saved_week))
        s.currentPlan == null && next == null -> OnToday(stringResource(Res.string.home_no_plan_title), stringResource(Res.string.home_no_plan_text))
        s.todayDay?.restDay == true -> OnToday(stringResource(Res.string.home_rest_day_title), next)
        else -> OnToday(stringResource(Res.string.home_nothing_today_title), next)
    }
}

/** The one thing to do about today. */
@Composable
private fun TodayActions(
    s: HomeState,
    onOpenWorkout: (String) -> Unit,
    onNewPlan: () -> Unit,
    garmin: GarminSendingState,
    onSend: (PlannedWorkout) -> Unit,
    onSetUpWatch: () -> Unit,
    onRecord: () -> Unit,
    onRetry: () -> Unit,
    hint: UiText?,
    quiet: Boolean,
) {
    val toDo = s.toDo
    val done = s.done
    val wide = Modifier.fillMaxWidth()
    when {
        toDo != null -> {
            // The phone records it; a watch is an extra for who has one connected.
            val canSend = garmin.canSend(toDo, s.today)
            val record = toDo.definition.sport in RecordSports
            if (record) {
                val name = stringResource(Res.string.home_start_run)
                val tagged = wide.testTag(TestTags.START_WORKOUT)
                if (quiet) FitSecondaryButton(name, onRecord, tagged, container = FitColors.Lifted) else FitPrimaryButton(name, onRecord, tagged)
            }
            if (canSend && garmin.sent(toDo)) {
                val below = Modifier.padding(top = if (record) 10.dp else 0.dp)
                if (garmin.blocked) SentToGarmin(garmin, null, onSetUpWatch, below) else SmallNote(stringResource(Res.string.garmin_sent), below.testTag(TestTags.GARMIN_SENT))
            } else if (canSend) {
                val name = stringResource(Res.string.garmin_send)
                if (quiet || record) FitSecondaryButton(name, { onSend(toDo) }, wide.padding(top = if (record) 8.dp else 0.dp), loading = garmin.busy, container = FitColors.Lifted)
                else FitPrimaryButton(name, { onSend(toDo) }, wide, loading = garmin.busy)
            }
            if (toDo.suggestedActivityId != null) {
                FitRow(stringResource(Res.string.calendar_run_may_match), Modifier.padding(top = 8.dp), onClick = { onOpenWorkout(toDo.id) })
            }
            hint?.let { SmallNote(it.resolve(), Modifier.padding(top = 12.dp).testTag(TestTags.HOME_HINT)) }
        }
        done != null || s.runs.isNotEmpty() -> Unit
        s.week == null -> FitSecondaryButton(stringResource(Res.string.action_try_again), onRetry, wide, container = FitColors.Lifted)
        s.currentPlan == null && s.next == null -> {
            FitPrimaryButton(stringResource(Res.string.home_make_plan), onNewPlan, wide)
            // Nothing run yet: the other way to begin.
            if (s.lastRun == null) FitSecondaryButton(stringResource(Res.string.home_first_run), onRecord, wide.padding(top = 8.dp), container = FitColors.Lifted)
        }
    }
}

/** Whatever else the day holds. */
@Composable
private fun AlsoToday(s: HomeState, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit) {
    val main = s.toDo ?: s.done
    val alsoWorkouts = s.todayDay?.workouts.orEmpty().filter { it != main }
    val alsoRuns = if (main == null) s.runs.drop(1) else s.runs
    if (alsoWorkouts.isNotEmpty() || alsoRuns.isNotEmpty()) {
        RowsCard(
            alsoWorkouts.map<PlannedWorkout, @Composable () -> Unit> { w ->
                {
                    FitRow(
                        w.title.resolve(),
                        remark = listOfNotNull(TrainingFormat.stateLabel(TrainingFormat.state(w, s.today)).takeUnless { w.isStrength && w.status == ScheduledWorkoutStatus.PLANNED }, workoutLine(w, s.units)).joinedBy(", ").resolve(),
                        onClick = { onOpenWorkout(w.id) },
                    )
                }
            } + alsoRuns.map<ActivitySummary, @Composable () -> Unit> { a -> { FitRow(a.name, remark = ActivityFormat.lineWithSize(a, s.units).resolve(), onClick = { onOpenActivity(a.id) }) } },
            Modifier.padding(top = CARD_GAP),
        )
    }
}

/** "Next: Tuesday, Easy run, 8 km". */
@Composable
private fun nextWords(w: PlannedWorkout, s: HomeState): String =
    stringResource(Res.string.home_next_run, Dates.comingWords(w.scheduledOn, s.today).resolve(), WorkoutWords.nameAndSize(w, s.units).resolve())

/** "Tomorrow: Long run, 14 km", leading to it. */
@Composable
private fun NextRow(w: PlannedWorkout, s: HomeState, onClick: () -> Unit) {
    val day = stringResource(Res.string.home_tomorrow, Dates.comingWords(w.scheduledOn, s.today).resolve())
    val what = WorkoutWords.nameAndSize(w, s.units).resolve()
    val strong = MaterialTheme.typography.titleMedium.toSpanStyle()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = FitColors.Muted)) { append("$day ") }
                withStyle(strong) { append(what) }
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
    }
}
