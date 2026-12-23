package io.fitplatform.shared.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import io.fitplatform.contracts.api.friends.BetDto
import io.fitplatform.contracts.api.friends.CrewBattleDto
import io.fitplatform.contracts.api.friends.CrewBattleState
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendRunDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveRunDto
import io.fitplatform.contracts.api.friends.RivalDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitSwitchRow
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankBadge
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.reminders.BirthdayNews
import io.fitplatform.shared.reminders.RivalNews
import io.fitplatform.shared.reminders.RivalNoteRow
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.battle_against
import io.fitplatform.shared.resources.battle_ask
import io.fitplatform.shared.resources.battle_asked
import io.fitplatform.shared.resources.battle_draw
import io.fitplatform.shared.resources.battle_from
import io.fitplatform.shared.resources.battle_invited
import io.fitplatform.shared.resources.battle_lost
import io.fitplatform.shared.resources.battle_no
import io.fitplatform.shared.resources.battle_rule
import io.fitplatform.shared.resources.battle_take_back
import io.fitplatform.shared.resources.battle_text
import io.fitplatform.shared.resources.battle_us
import io.fitplatform.shared.resources.battle_won
import io.fitplatform.shared.resources.battle_yes
import io.fitplatform.shared.resources.bet_ask
import io.fitplatform.shared.resources.birthday_today
import io.fitplatform.shared.resources.birthday_wish
import io.fitplatform.shared.resources.crew_done
import io.fitplatform.shared.resources.crew_go
import io.fitplatform.shared.resources.crew_join
import io.fitplatform.shared.resources.crew_leave
import io.fitplatform.shared.resources.crew_leave_ok
import io.fitplatform.shared.resources.crew_leave_text
import io.fitplatform.shared.resources.crew_name
import io.fitplatform.shared.resources.crew_note
import io.fitplatform.shared.resources.crew_of
import io.fitplatform.shared.resources.crew_runners
import io.fitplatform.shared.resources.crew_start
import io.fitplatform.shared.resources.crew_text
import io.fitplatform.shared.resources.crew_title
import io.fitplatform.shared.resources.friends_share_birthday
import io.fitplatform.shared.resources.friends_share_birthday_text
import io.fitplatform.shared.resources.friends_share_race
import io.fitplatform.shared.resources.friends_share_race_text
import io.fitplatform.shared.resources.plus_give
import io.fitplatform.shared.resources.plus_give_ok
import io.fitplatform.shared.resources.plus_give_text
import io.fitplatform.shared.resources.plus_give_title
import io.fitplatform.shared.resources.plus_given
import io.fitplatform.shared.resources.relay_start
import io.fitplatform.shared.resources.relay_stop
import io.fitplatform.shared.resources.relay_stop_ok
import io.fitplatform.shared.resources.relay_stop_text
import io.fitplatform.shared.resources.rival_ahead
import io.fitplatform.shared.resources.rival_behind
import io.fitplatform.shared.resources.duel_even
import io.fitplatform.shared.resources.duel_title
import io.fitplatform.shared.resources.duel_weeks
import io.fitplatform.shared.resources.duel_you
import io.fitplatform.shared.resources.friends_add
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
import io.fitplatform.shared.resources.friends_send
import io.fitplatform.shared.resources.friends_share
import io.fitplatform.shared.resources.friends_share_runs
import io.fitplatform.shared.resources.friends_share_runs_text
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.resources.friends_week
import io.fitplatform.shared.resources.safety_open
import io.fitplatform.shared.resources.value_percent
import io.fitplatform.shared.safety.Other
import io.fitplatform.shared.safety.SafetySheet
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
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
    /** What is written under a run didn't work. */
    val sayError: String? = null,
    /** A run to race was handed to the recorder: time to go there. */
    val raceReady: Boolean = false,
)

class FriendsViewModel(private val repo: FriendsRepository, profiles: ProfileRepository? = null, news: RivalNews? = null, private val recorder: RunRecorder? = null, private val games: FriendGamesRepository? = null, birthdays: BirthdayNews? = null) : ViewModel() {
    private val _state = MutableStateFlow(FriendsState())
    val state: StateFlow<FriendsState> = _state.asStateFlow()

    init {
        // Seen here, so no note about it later.
        if (news != null) viewModelScope.launch { _state.map { it.friends }.filterNotNull().distinctUntilChanged().collect { news.seenInApp(it.rival) } }
        if (birthdays != null) viewModelScope.launch { _state.map { it.friends }.filterNotNull().distinctUntilChanged().collect { birthdays.seenInApp(it) } }
        if (profiles != null) viewModelScope.launch { profiles.observe().collect { p -> if (p != null) _state.update { it.copy(units = p.unitSystem) } } }
    }

    fun refresh() = ask({ repo.get() }) { copy(friends = it) }
    fun invite() = ask({ repo.invite() }) { copy(invite = it) }
    fun inviteSeen() = _state.update { it.copy(invite = null) }
    fun adding(open: Boolean) = _state.update { it.copy(adding = open, code = "", codeError = null) }
    fun code(v: String) = _state.update { it.copy(code = v, codeError = null) }
    fun remove(id: String) = ask({ repo.remove(id) }) { copy(friends = it) }
    fun rival(id: String?) = ask({ repo.rival(id) }) { copy(friends = it) }
    fun shareRuns(on: Boolean, racing: Boolean? = null) = ask({ repo.shareRuns(on, racing) }) { copy(friends = it) }
    fun askBattle(crew: String) = ask({ repo.askBattle(crew) }) { copy(friends = it) }
    fun answerBattle(id: String, yes: Boolean) = ask({ repo.answerBattle(id, yes) }) { copy(friends = it) }
    fun unsay(comment: String) = ask({ repo.unsay(comment) }) { copy(friends = it) }
    fun saying() = _state.update { it.copy(sayError = null) }

    /** Writes [text] under a run; [done] once it is there. */
    fun say(runId: String, text: String, done: () -> Unit) {
        if (_state.value.busy || text.isBlank()) return
        _state.update { it.copy(busy = true, sayError = null) }
        viewModelScope.launch {
            val r = repo.say(runId, text.trim())
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false, friends = r.value)
                    is Outcome.Failure -> s.copy(busy = false, sayError = (r.error as? AppError.Validation)?.fieldErrors?.get("text") ?: r.error.userMessage())
                }
            }
            if (r is Outcome.Success) done()
        }
    }

    /** The next recording races this run. */
    fun race(run: FriendRunDto) = ask({ repo.ghost(run.id) }) { recorder?.race(it); copy(raceReady = true) }
    fun raceSeen() = _state.update { it.copy(raceReady = false) }
    fun cheer(run: FriendRunDto) = ask({ repo.cheer(run.id, !run.cheered) }) { copy(friends = it) }
    fun crew(id: String?) = ask({ repo.crew(id) }) { copy(friends = it) }
    fun shout(run: LiveRunDto, cheer: LiveCheer) = play({ shout(run.id, cheer) })
    fun startRelay(legM: Int) = play({ startRelay(legM) })
    fun stopRelay() = play({ stopRelay() })
    fun shareBirthday(on: Boolean) = play({ shareBirthday(on) })
    fun wish(friend: FriendDto) = play({ wish(friend.id) })
    fun askBet(friend: FriendDto, meters: Int, until: LocalDate) = play({ askBet(friend.id, meters, until) })
    fun answerBet(bet: BetDto, yes: Boolean) = play({ answerBet(bet.id, yes) })

    private fun play(call: suspend FriendGamesRepository.() -> Outcome<FriendsDto>) {
        val games = games ?: return
        ask({ games.call() }) { copy(friends = it) }
    }

    /** How far those out running are now; nothing on the page says that it asks. */
    suspend fun look() {
        if (_state.value.busy) return
        val r = repo.get()
        if (r is Outcome.Success) _state.update { if (it.busy) it else it.copy(friends = r.value) }
    }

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
    var other by remember { mutableStateOf<Other?>(null) }
    var crewName by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var betting by remember { mutableStateOf<FriendDto?>(null) }
    var relay by remember { mutableStateOf<RelayAsk?>(null) }
    val plus = koinInject<PlusBook>()
    val plusNow by plus.state.collectAsStateWithLifecycle()
    var giving by remember { mutableStateOf<FriendDto?>(null) }
    var given by remember { mutableStateOf<Pair<UiText, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    KeepLooking(vm, always = true)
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
        given?.let { (text, wrong) -> messagePart(text, wrong, { given = null }, key = "given") }
        if (s.friends == null) {
            if (s.busy) loadingPart() else part(key = "again") { FitSecondaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (alone) {
            part(key = "alone") { EmptyState(FitIcons.Medal, stringResource(Res.string.friends_none_title), stringResource(Res.string.friends_none_text)) }
        } else {
            s.friends?.live.orEmpty().forEach { run -> part(key = "live-${run.id}") { LiveCard(run, s.units, s.busy, vm::shout, Modifier.padding(bottom = 14.dp)) } }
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
                                    f.name, Modifier.weight(1f), remark = if (f.birthday) stringResource(Res.string.birthday_today) else f.badge?.let { "${it.face()} ${stringResource(it.words())}" }, value = RecoveryFormat.grouped(f.weekPoints), titleColor = if (f.you) FitColors.Accent else FitColors.White,
                                    onClick = if (f.you) null else ({ picked = f }),
                                )
                            }
                        }
                    },
                    Modifier.testTag(TestTags.FRIENDS),
                )
            }
            betParts(s, vm)
            crewParts(s, vm, onLeave = { leaving = true }, onAsk = { asking = true }, onRelay = { a -> if (a == RelayAsk.START) plus.need { relay = a } else relay = a })
            sharingPart(s, vm)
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
    if (asking) {
        FitSheet(stringResource(Res.string.battle_ask), onDismiss = { asking = false }, subtitle = stringResource(Res.string.battle_text)) { sheet ->
            RowsCard(s.friends?.opponents.orEmpty().map { c -> @Composable { FitRow(c.name, value = pluralStringResource(Res.plurals.crew_runners, c.runners, c.runners), onClick = { vm.askBattle(c.id); sheet.close() }) } })
        }
    }
    betting?.let { f -> BetSheet(f, s.units, onBet = { meters, until -> vm.askBet(f, meters, until) }) { betting = null } }
    when (relay) {
        RelayAsk.START -> RelaySheet(s.units, vm::startRelay) { relay = null }
        RelayAsk.STOP -> ConfirmDialog(
            stringResource(Res.string.relay_stop), stringResource(Res.string.relay_stop_text), stringResource(Res.string.relay_stop_ok),
            onConfirm = vm::stopRelay, onDismiss = { relay = null },
        )
        null -> Unit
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
            if (f.birthday && !f.wished) {
                FitSecondaryButton(stringResource(Res.string.birthday_wish), { picked = null; vm.wish(f) }, Modifier.fillMaxWidth().padding(bottom = 8.dp), container = FitColors.Lifted)
            }
            FitPrimaryButton(
                stringResource(if (rival) Res.string.friends_drop_rival else Res.string.friends_make_rival),
                { picked = null; vm.rival(f.id.takeIf { !rival }) }, Modifier.fillMaxWidth().testTag(TestTags.MAKE_RIVAL),
            )
            FitSecondaryButton(stringResource(Res.string.bet_ask), { picked = null; plus.need { betting = f } }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.BET_ASK), container = FitColors.Lifted)
            if (f.id in plusNow?.giveTo.orEmpty()) {
                FitSecondaryButton(stringResource(Res.string.plus_give), { picked = null; giving = f }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.PLUS_GIVE), container = FitColors.Lifted)
            }
            FitSecondaryButton(stringResource(Res.string.friends_remove), { picked = null; removing = f }, Modifier.fillMaxWidth().padding(top = 8.dp), container = FitColors.Lifted)
            FitTextButton(stringResource(Res.string.safety_open), { picked = null; other = Other(f.id, f.name) }, Modifier.fillMaxWidth().padding(top = 4.dp).testTag(TestTags.SAFETY))
        }
    }
    other?.let { SafetySheet(it, onBlocked = vm::refresh, onDismiss = { other = null }) }
    giving?.let { f ->
        ConfirmDialog(
            stringResource(Res.string.plus_give_title, f.name), stringResource(Res.string.plus_give_text), stringResource(Res.string.plus_give_ok),
            onConfirm = { scope.launch { given = plus.give(f.id)?.let { UiText.Plain(it.userMessage()) to true } ?: (uiText(Res.string.plus_given, f.name) to false) } },
            onDismiss = { giving = null },
        )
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
            Side(stringResource(Res.string.duel_you), RecoveryFormat.grouped(r.yourPoints), FitColors.Accent, Alignment.Start)
            Side(r.name, RecoveryFormat.grouped(r.points), FitColors.White, Alignment.End)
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
private fun Side(name: String, value: String, color: Color, align: Alignment.Horizontal) = Column(horizontalAlignment = align) {
    Text(value, style = MaterialTheme.typography.displayMedium, color = color)
    Text(name, Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun LazyListScope.crewParts(s: FriendsState, vm: FriendsViewModel, onLeave: () -> Unit, onAsk: () -> Unit, onRelay: (RelayAsk) -> Unit) {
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
            s.friends?.relay?.let { r -> RelayCard(r, s.units, Modifier.padding(top = 8.dp)) { onRelay(RelayAsk.STOP) } }
            if (s.friends?.relay?.done != false && crew.members.size > 1) FitSecondaryButton(stringResource(Res.string.relay_start), { onRelay(RelayAsk.START) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.RELAY_START), enabled = !s.busy)
            s.friends?.battles.orEmpty().forEach { b -> Column(Modifier.padding(top = 8.dp)) { BattleCard(b, s.busy) { yes -> vm.answerBattle(b.id, yes) } } }
            if (s.friends?.opponents.orEmpty().isNotEmpty()) FitSecondaryButton(stringResource(Res.string.battle_ask), onAsk, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.BATTLE_ASK), enabled = !s.busy)
        }
        SmallNote(stringResource(Res.string.crew_note), Modifier.padding(top = 10.dp))
        if (crew != null) FitTextButton(stringResource(Res.string.crew_leave), onLeave, Modifier.fillMaxWidth(), enabled = !s.busy)
    }
}

private fun LazyListScope.sharingPart(s: FriendsState, vm: FriendsViewModel) {
    val f = s.friends ?: return
    part(key = "sharing", top = 26.dp) {
        RowsCard(
            listOfNotNull(
                { FitSwitchRow(stringResource(Res.string.friends_share_runs), f.sharesRuns, { vm.shareRuns(it) }, Modifier.testTag(TestTags.SHARE_RUNS), stringResource(Res.string.friends_share_runs_text), enabled = !s.busy) },
                if (!f.sharesRuns) null else ({ FitSwitchRow(stringResource(Res.string.friends_share_race), f.racing, { vm.shareRuns(true, it) }, Modifier.testTag(TestTags.SHARE_RACE), stringResource(Res.string.friends_share_race_text), enabled = !s.busy) }),
                f.sharesBirthday?.let { on -> { FitSwitchRow(stringResource(Res.string.friends_share_birthday), on, { vm.shareBirthday(it) }, Modifier.testTag(TestTags.SHARE_BIRTHDAY), stringResource(Res.string.friends_share_birthday_text), enabled = !s.busy) } },
            ),
        )
    }
}

/** Your crew against others: what is asked, on, coming, or just over. */
@Composable
private fun BattleCard(b: CrewBattleDto, busy: Boolean, onAnswer: (Boolean) -> Unit) = FitCard(Modifier.fillMaxWidth().testTag(TestTags.BATTLE)) {
    val lead = b.percent - b.otherPercent
    Text(
        when (b.state) {
            CrewBattleState.ASKED -> stringResource(Res.string.battle_asked, b.name)
            CrewBattleState.INVITED -> stringResource(Res.string.battle_invited, b.name)
            CrewBattleState.COMING, CrewBattleState.RUNNING -> stringResource(Res.string.battle_against, b.name)
            CrewBattleState.DONE -> stringResource(if (lead > 0) Res.string.battle_won else if (lead < 0) Res.string.battle_lost else Res.string.battle_draw, b.name)
        },
        style = MaterialTheme.typography.titleLarge, color = if (b.state == CrewBattleState.DONE && lead > 0) FitColors.Accent else FitColors.White,
    )
    when (b.state) {
        CrewBattleState.INVITED -> Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FitSecondaryButton(stringResource(Res.string.battle_no), { onAnswer(false) }, Modifier.weight(1f), enabled = !busy, container = FitColors.Lifted)
            FitPrimaryButton(stringResource(Res.string.battle_yes), { onAnswer(true) }, Modifier.weight(1f).testTag(TestTags.BATTLE + "-yes"), enabled = !busy)
        }
        CrewBattleState.ASKED -> FitSecondaryButton(stringResource(Res.string.battle_take_back), { onAnswer(false) }, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = !busy, container = FitColors.Lifted)
        CrewBattleState.COMING -> b.monday?.let { Text(stringResource(Res.string.battle_from, Dates.dayMonth(it).resolve()), Modifier.padding(top = 4.dp), color = FitColors.Muted) }
        CrewBattleState.RUNNING, CrewBattleState.DONE -> {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Side(stringResource(Res.string.battle_us), stringResource(Res.string.value_percent, "${b.percent}"), FitColors.Accent, Alignment.Start)
                Side(b.name, stringResource(Res.string.value_percent, "${b.otherPercent}"), FitColors.White, Alignment.End)
            }
            val all = b.share + b.otherShare
            FitBar(if (all == 0.0) 0.5f else (b.share / all).toFloat(), Modifier.padding(top = 12.dp), color = FitColors.Accent)
            if (b.state == CrewBattleState.RUNNING) Text(stringResource(Res.string.battle_rule), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
    }
}
