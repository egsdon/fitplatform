package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendRunDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.RivalDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankBadge
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.reminders.RivalNews
import io.fitplatform.shared.reminders.RivalNoteRow
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.crew_done
import io.fitplatform.shared.resources.crew_go
import io.fitplatform.shared.resources.crew_join
import io.fitplatform.shared.resources.crew_leave
import io.fitplatform.shared.resources.crew_leave_ok
import io.fitplatform.shared.resources.crew_leave_text
import io.fitplatform.shared.resources.crew_name
import io.fitplatform.shared.resources.crew_note
import io.fitplatform.shared.resources.crew_of
import io.fitplatform.shared.resources.crew_start
import io.fitplatform.shared.resources.crew_text
import io.fitplatform.shared.resources.crew_title
import io.fitplatform.shared.resources.rival_ahead
import io.fitplatform.shared.resources.rival_behind
import io.fitplatform.shared.resources.duel_even
import io.fitplatform.shared.resources.duel_title
import io.fitplatform.shared.resources.duel_weeks
import io.fitplatform.shared.resources.duel_you
import io.fitplatform.shared.resources.friends_add
import io.fitplatform.shared.resources.friends_cheer
import io.fitplatform.shared.resources.friends_cheer_count
import io.fitplatform.shared.resources.friends_cheered
import io.fitplatform.shared.resources.friends_code
import io.fitplatform.shared.resources.friends_code_known
import io.fitplatform.shared.resources.friends_code_text
import io.fitplatform.shared.resources.friends_drop_rival
import io.fitplatform.shared.resources.friends_have_code
import io.fitplatform.shared.resources.friends_invite
import io.fitplatform.shared.resources.friends_make_rival
import io.fitplatform.shared.resources.friends_none_text
import io.fitplatform.shared.resources.friends_none_title
import io.fitplatform.shared.resources.friends_note
import io.fitplatform.shared.resources.friends_place
import io.fitplatform.shared.resources.friends_remove
import io.fitplatform.shared.resources.friends_remove_text
import io.fitplatform.shared.resources.friends_remove_title
import io.fitplatform.shared.resources.friends_runs
import io.fitplatform.shared.resources.friends_send
import io.fitplatform.shared.resources.friends_share
import io.fitplatform.shared.resources.friends_share_runs
import io.fitplatform.shared.resources.friends_share_runs_text
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.resources.friends_week
import io.fitplatform.shared.resources.reminder_off
import io.fitplatform.shared.resources.reminder_on
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class FriendsState(
    val friends: FriendsDto? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** A code just made, to send. */
    val invite: InviteDto? = null,
    /** Whether the sheet for a friend's code is open, what is in it, and why it didn't work. */
    val adding: Boolean = false,
    val code: String = "",
    val codeError: String? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** Whether a new crew is being named, and why its name didn't work. */
    val naming: Boolean = false,
    val nameError: String? = null,
)

class FriendsViewModel(private val repo: FriendsRepository, profiles: ProfileRepository? = null, news: RivalNews? = null) : ViewModel() {
    private val _state = MutableStateFlow(FriendsState())
    val state: StateFlow<FriendsState> = _state.asStateFlow()

    init {
        // Seen here, so no note about it later.
        if (news != null) viewModelScope.launch { _state.map { it.friends }.filterNotNull().distinctUntilChanged().collect { news.seenInApp(it.rival) } }
        if (profiles != null) viewModelScope.launch { profiles.observe().collect { p -> if (p != null) _state.update { it.copy(units = p.unitSystem) } } }
    }

    fun refresh() = ask({ repo.get() }) { copy(friends = it) }
    fun invite() = ask({ repo.invite() }) { copy(invite = it) }
    fun inviteSeen() = _state.update { it.copy(invite = null) }
    fun adding(open: Boolean) = _state.update { it.copy(adding = open, code = "", codeError = null) }
    fun code(v: String) = _state.update { it.copy(code = v, codeError = null) }
    fun remove(id: String) = ask({ repo.remove(id) }) { copy(friends = it) }
    fun rival(id: String?) = ask({ repo.rival(id) }) { copy(friends = it) }
    fun shareRuns(on: Boolean) = ask({ repo.shareRuns(on) }) { copy(friends = it) }
    fun cheer(run: FriendRunDto) = ask({ repo.cheer(run.id, !run.cheered) }) { copy(friends = it) }
    fun crew(id: String?) = ask({ repo.crew(id) }) { copy(friends = it) }
    fun naming(open: Boolean) = _state.update { it.copy(naming = open, nameError = null) }

    fun startCrew(name: String) {
        if (_state.value.busy || name.isBlank()) return
        _state.update { it.copy(busy = true, nameError = null) }
        viewModelScope.launch {
            val r = repo.startCrew(name.trim())
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false, friends = r.value, naming = false)
                    is Outcome.Failure -> s.copy(busy = false, nameError = (r.error as? AppError.Validation)?.fieldErrors?.get("name") ?: r.error.userMessage())
                }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun add() {
        val code = _state.value.code.trim()
        if (_state.value.busy || code.isEmpty()) return
        _state.update { it.copy(busy = true, codeError = null) }
        viewModelScope.launch {
            val r = repo.add(code)
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false, friends = r.value, adding = false, code = "")
                    is Outcome.Failure -> s.copy(busy = false, codeError = (r.error as? AppError.Validation)?.fieldErrors?.get("code") ?: r.error.userMessage())
                }
            }
        }
    }

    private fun <T> ask(call: suspend () -> Outcome<T>, done: FriendsState.(T) -> FriendsState) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = call()
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false).done(r.value)
                    is Outcome.Failure -> s.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }
}

/** Place among friends by [points]; those with the same share one. */
internal fun placeOf(f: FriendDto, all: List<FriendDto>): Int = 1 + all.count { it.weekPoints > f.weekPoints }

/** You and your friends by this week's points, and the codes that bring more of them. */
@Composable
fun FriendsScreen(onBack: () -> Unit) {
    val vm = koinViewModel<FriendsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val share = rememberTextSharer()
    var removing by remember { mutableStateOf<FriendDto?>(null) }
    var picked by remember { mutableStateOf<FriendDto?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var crewName by remember { mutableStateOf("") }
    val today = ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val runners = s.friends?.runners.orEmpty()
    val me = runners.firstOrNull { it.you }
    val alone = runners.size < 2
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 120.dp) {
                SkyTitle(stringResource(Res.string.friends_title))
                if (me != null && !alone) SkyLineText(stringResource(Res.string.friends_place, placeOf(me, runners), runners.size))
            }
        },
        bar = { BackButton(onBack) },
        refreshing = s.busy && s.friends != null,
        onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        if (s.friends == null) {
            if (s.busy) loadingPart() else part(key = "again") { FitSecondaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (alone) {
            part(key = "alone") { EmptyState(FitIcons.Medal, stringResource(Res.string.friends_none_title), stringResource(Res.string.friends_none_text)) }
        } else {
            s.friends?.rival?.let { r -> part(key = "duel") { Column(Modifier.padding(bottom = 22.dp)) { DuelCard(r); RivalNoteRow(r.name, Modifier.padding(top = 10.dp)) } } }
            part(key = "week") {
                SectionTitle(stringResource(Res.string.friends_week))
                RowsCard(
                    runners.map { f ->
                        @Composable {
                            val rank = RankMath.at(f.points)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${placeOf(f, runners)}", Modifier.widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
                                RankBadge(rank?.tier, rank?.division, size = 34.dp)
                                FitRow(
                                    f.name, Modifier.weight(1f), value = RecoveryFormat.grouped(f.weekPoints), titleColor = if (f.you) FitColors.Accent else FitColors.White,
                                    onClick = if (f.you) null else ({ picked = f }),
                                )
                            }
                        }
                    },
                    Modifier.testTag(TestTags.FRIENDS),
                )
            }
            crewParts(s, vm, onLeave = { leaving = true })
            runsParts(s, vm, today)
        }
        part(key = "invite", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FitPrimaryButton(stringResource(Res.string.friends_invite), vm::invite, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_INVITE), enabled = !s.busy)
                FitSecondaryButton(stringResource(Res.string.friends_have_code), { vm.adding(true) }, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_CODE))
                SmallNote(stringResource(Res.string.friends_note), Modifier.fillMaxWidth().padding(top = 6.dp), align = TextAlign.Center)
            }
        }
    }

    s.invite?.let { invite ->
        val text = stringResource(Res.string.friends_share, invite.code)
        FitSheet(
            stringResource(Res.string.friends_invite), onDismiss = vm::inviteSeen,
            buttons = { FitPrimaryButton(stringResource(Res.string.friends_send), { share(text) }, Modifier.weight(1f).testTag(TestTags.FRIENDS_SEND)) },
        ) {
            Text(invite.code, Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag(TestTags.FRIENDS_SEND + "-code"), style = MaterialTheme.typography.displayMedium, color = FitColors.Accent, textAlign = TextAlign.Center)
            SmallNote(stringResource(Res.string.friends_code_text), Modifier.fillMaxWidth(), align = TextAlign.Center)
            if (!invite.opensAccount) SmallNote(stringResource(Res.string.friends_code_known), Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
    if (s.adding) {
        FitSheet(
            stringResource(Res.string.friends_have_code), onDismiss = { vm.adding(false) },
            buttons = { FitPrimaryButton(stringResource(Res.string.friends_add), vm::add, Modifier.weight(1f).testTag(TestTags.FRIENDS_ADD), enabled = s.code.isNotBlank(), loading = s.busy) },
        ) {
            FitTextField(s.code, vm::code, stringResource(Res.string.friends_code), Modifier.testTag(TestTags.FRIENDS_CODE + "-field"), error = s.codeError, container = FitColors.Field)
        }
    }
    if (s.naming) {
        FitSheet(
            stringResource(Res.string.crew_start), onDismiss = { vm.naming(false) }, subtitle = stringResource(Res.string.crew_text),
            buttons = { FitPrimaryButton(stringResource(Res.string.crew_go), { vm.startCrew(crewName) }, Modifier.weight(1f).testTag(TestTags.CREW_START + "-go"), enabled = crewName.isNotBlank(), loading = s.busy) },
        ) {
            FitTextField(crewName, { crewName = it.take(CrewDto.MAX_NAME) }, stringResource(Res.string.crew_name), Modifier.testTag(TestTags.CREW_NAME), error = s.nameError, container = FitColors.Field)
        }
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(Res.string.crew_leave), stringResource(Res.string.crew_leave_text), stringResource(Res.string.crew_leave_ok),
            onConfirm = { vm.crew(null) }, onDismiss = { leaving = false },
        )
    }
    picked?.let { f ->
        val rival = s.friends?.rival?.id == f.id
        FitSheet(f.name, onDismiss = { picked = null }) {
            FitPrimaryButton(
                stringResource(if (rival) Res.string.friends_drop_rival else Res.string.friends_make_rival),
                { picked = null; vm.rival(f.id.takeIf { !rival }) }, Modifier.fillMaxWidth().testTag(TestTags.MAKE_RIVAL),
            )
            FitSecondaryButton(stringResource(Res.string.friends_remove), { picked = null; removing = f }, Modifier.fillMaxWidth().padding(top = 8.dp), container = FitColors.Lifted)
        }
    }
    removing?.let { f ->
        ConfirmDialog(
            stringResource(Res.string.friends_remove_title, f.name), stringResource(Res.string.friends_remove_text), stringResource(Res.string.friends_remove),
            onConfirm = { vm.remove(f.id) }, onDismiss = { removing = null },
        )
    }
}

/** The week against your rival: both sides' points, who leads, and how the last weeks went. */
@Composable
internal fun DuelCard(r: RivalDto, onClick: (() -> Unit)? = null) {
    val gap = r.yourPoints - r.points
    val all = r.yourPoints + r.points
    val content: @Composable ColumnScope.() -> Unit = {
        Text(stringResource(Res.string.duel_title, r.name), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Side(stringResource(Res.string.duel_you), r.yourPoints, FitColors.Accent, Alignment.Start)
            Side(r.name, r.points, FitColors.White, Alignment.End)
        }
        // Your share of all the points of both, from the left.
        FitBar(if (all == 0) 0.5f else r.yourPoints.toFloat() / all, Modifier.padding(top = 12.dp), color = FitColors.Accent)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val line = when {
                gap > 0 -> stringResource(Res.string.rival_ahead, RecoveryFormat.grouped(gap))
                gap < 0 -> stringResource(Res.string.rival_behind, RecoveryFormat.grouped(-gap))
                else -> stringResource(Res.string.duel_even)
            }
            Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (r.weeksWon + r.weeksLost > 0) Text(stringResource(Res.string.duel_weeks, r.weeksWon, r.weeksLost), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
    }
    FitCard(Modifier.testTag(TestTags.DUEL), onClick = onClick, content = content)
}

@Composable
private fun Side(name: String, points: Int, color: Color, align: Alignment.Horizontal) = Column(horizontalAlignment = align) {
    Text(RecoveryFormat.grouped(points), style = MaterialTheme.typography.displayMedium, color = color)
    Text(name, Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun LazyListScope.crewParts(s: FriendsState, vm: FriendsViewModel, onLeave: () -> Unit) {
    val crew = s.friends?.crew
    part(key = "crew", top = 26.dp) {
        SectionTitle(crew?.name ?: stringResource(Res.string.crew_title))
        if (crew == null) {
            val open = s.friends?.crews.orEmpty()
            if (open.isNotEmpty()) {
                RowsCard(
                    open.map { c -> @Composable { FitRow(c.name, trailing = { FitSecondaryButton(stringResource(Res.string.crew_join), { vm.crew(c.id) }, enabled = !s.busy) }) } },
                    Modifier.padding(bottom = 8.dp),
                )
            }
            FitSecondaryButton(stringResource(Res.string.crew_start), { vm.naming(true) }, Modifier.fillMaxWidth().testTag(TestTags.CREW_START))
        } else {
            FitCard(Modifier.testTag(TestTags.CREW)) {
                val done = ActivityFormat.distanceShort(crew.doneM, s.units).resolve()
                val goal = ActivityFormat.distanceRound(crew.goalM, s.units)?.resolve().orEmpty()
                val met = crew.doneM >= crew.goalM
                Text(if (met) stringResource(Res.string.crew_done, done) else stringResource(Res.string.crew_of, done, goal), style = MaterialTheme.typography.titleLarge)
                FitBar((crew.doneM / crew.goalM).toFloat(), Modifier.padding(top = 12.dp, bottom = 6.dp), color = FitColors.Accent)
                crew.members.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(m.name, Modifier.weight(1f), color = if (m.you) FitColors.Accent else FitColors.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ActivityFormat.distanceShort(m.doneM, s.units).resolve(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            FitSecondaryButton(stringResource(Res.string.crew_leave), onLeave, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !s.busy)
        }
        SmallNote(stringResource(Res.string.crew_note), Modifier.padding(top = 10.dp))
    }
}

private fun LazyListScope.runsParts(s: FriendsState, vm: FriendsViewModel, today: LocalDate) {
    val f = s.friends ?: return
    val zone = TimeZone.currentSystemDefault()
    part(key = "runs", top = 26.dp) {
        SectionTitle(stringResource(Res.string.friends_runs))
        f.cheers.take(3).forEach { c ->
            val size = c.distanceM?.let { ActivityFormat.distanceShort(it, s.units).resolve() }
            if (size != null) Text(
                stringResource(Res.string.friends_cheered, c.names.joinToString(), size), Modifier.padding(start = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = FitColors.Accent,
            )
        }
        RowsCard(
            f.runs.map { run ->
                @Composable {
                    val size = ActivityFormat.inTime(run.distanceM?.let { ActivityFormat.distanceShort(it, s.units) }, run.movingS).resolve()
                    FitRow(
                        run.name, remark = listOf(size, ActivityFormat.startWords(run.startAt, run.utcOffsetS, zone, today).resolve()).filter { it.isNotEmpty() }.joinToString("\n"),
                        trailing = {
                            FitChip(
                                if (run.cheers == 0) stringResource(Res.string.friends_cheer) else stringResource(Res.string.friends_cheer_count, run.cheers),
                                run.cheered, { vm.cheer(run) }, Modifier.testTag(TestTags.CHEER), enabled = !s.busy,
                            )
                        },
                    )
                }
            } + listOf<@Composable () -> Unit> {
                FitRow(
                    stringResource(Res.string.friends_share_runs), remark = stringResource(Res.string.friends_share_runs_text),
                    trailing = {
                        FitSegments(
                            listOf(false to stringResource(Res.string.reminder_off), true to stringResource(Res.string.reminder_on)),
                            f.sharesRuns, { on -> if (on != f.sharesRuns) vm.shareRuns(on) }, Modifier.width(112.dp).testTag(TestTags.SHARE_RUNS), container = FitColors.Raised,
                        )
                    },
                )
            },
        )
    }
}
