package io.fitplatform.shared.friends

import io.fitplatform.shared.resolve
import org.jetbrains.compose.resources.pluralStringResource
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.resources.tab_people
import io.fitplatform.shared.resources.feed_new
import io.fitplatform.shared.resources.people_rank
import io.fitplatform.shared.resources.board_title
import io.fitplatform.shared.resources.people_latest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import androidx.compose.foundation.lazy.LazyListScope
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.rank.RankNow
import io.fitplatform.shared.rank.RankBook
import io.fitplatform.shared.home.ClimbTop
import io.fitplatform.shared.home.Climb
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.fitplatform.contracts.api.friends.CrewBattleState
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
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.AppLinks
import io.fitplatform.shared.ServerLinks
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.rank.RankBadge
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.reminders.RivalNews
import io.fitplatform.shared.reminders.RivalNoteRow
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.battle_invited
import io.fitplatform.shared.resources.crew_text
import io.fitplatform.shared.resources.crew_title
import io.fitplatform.shared.resources.friends_share_link
import io.fitplatform.shared.resources.people_find
import io.fitplatform.shared.resources.person_open
import io.fitplatform.shared.resources.plus_give
import io.fitplatform.shared.resources.plus_give_ok
import io.fitplatform.shared.resources.plus_give_text
import io.fitplatform.shared.resources.plus_give_title
import io.fitplatform.shared.resources.plus_given
import io.fitplatform.shared.resources.privacy_title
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
import io.fitplatform.shared.resources.friends_remove
import io.fitplatform.shared.resources.friends_remove_text
import io.fitplatform.shared.resources.friends_remove_title
import io.fitplatform.shared.resources.friends_send
import io.fitplatform.shared.resources.friends_week
import io.fitplatform.shared.resources.safety_open
import io.fitplatform.shared.safety.Other
import io.fitplatform.shared.safety.SafetySheet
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

class FriendsViewModel(private val repo: FriendsRepository, profiles: ProfileRepository? = null, news: RivalNews? = null, private val recorder: RunRecorder? = null, private val games: FriendGamesRepository? = null, ranks: RankBook? = null) : ViewModel() {
    private val _state = MutableStateFlow(FriendsState())
    val state: StateFlow<FriendsState> = _state.asStateFlow()

    /** What you climb to without friends. */
    val rank: StateFlow<RankNow?> = ranks?.observe()?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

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

/** The People tab: the week's climb against your friends, their points, and what else there is to do together. */
@Composable
fun FriendsScreen(
    onFindPeople: () -> Unit, onOpenPerson: (String) -> Unit, onOpenPrivacy: () -> Unit, onOpenCrew: () -> Unit, onOpenFeed: () -> Unit, onOpenBoard: () -> Unit, onOpenRank: () -> Unit,
    /** How many of the latest runs weren't seen yet. */
    newInFeed: Int = 0,
) {
    val vm = koinViewModel<FriendsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val share = rememberTextSharer()
    var removing by remember { mutableStateOf<FriendDto?>(null) }
    var picked by remember { mutableStateOf<FriendDto?>(null) }
    var other by remember { mutableStateOf<Other?>(null) }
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
    val invited by AppLinks.invite.collectAsStateWithLifecycle()
    LaunchedEffect(invited) {
        val code = invited ?: return@LaunchedEffect
        vm.adding(true)
        vm.code(code)
        AppLinks.inviteTaken()
    }
    val runners = s.friends?.runners.orEmpty()
    val me = runners.firstOrNull { it.you }
    val alone = runners.size < 2
    val rank by vm.rank.collectAsStateWithLifecycle()
    // Until it is known whether there are friends, nothing: the other hill would show for a moment.
    val climb = remember(s.friends, s.error, rank) { s.friends?.let { Climb.of(it) } ?: if (s.friends != null || s.error != null) rank?.let { Climb.of(it) } else null }
    val out = s.friends?.live.orEmpty().firstOrNull { it.cheersLeft > 0 }
    var cheering by remember { mutableStateOf<LiveRunDto?>(null) }
    cheering?.let { run -> CheerSheet(run, vm::shout) { cheering = null } }
    val more: LazyListScope.() -> Unit = {
        part(key = "more", top = 26.dp) {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.people_latest), Modifier.testTag(TestTags.OPEN_FEED), onClick = onOpenFeed,
                            remark = if (newInFeed > 0) pluralStringResource(Res.plurals.feed_new, newInFeed, newInFeed) else null,
                        )
                    },
                    { FitRow(stringResource(Res.string.board_title), Modifier.testTag(TestTags.OPEN_BOARD), onClick = onOpenBoard) },
                    { FitRow(stringResource(Res.string.people_rank), Modifier.testTag(TestTags.OPEN_RANK), value = rank?.let { RankWords.name(it.rank).resolve() }, onClick = onOpenRank) },
                ),
            )
        }
    }
    FitPage(
        sky = true,
        top = { ClimbTop(climb, out, onRank = onOpenRank) { cheering = it } },
        bar = { PageTitle(stringResource(Res.string.tab_people)) },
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
                                PersonAvatar(f.id, f.name, f.photo, 40.dp)
                                RankBadge(rank?.tier, rank?.division, size = 28.dp)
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
            part(key = "crew", top = 26.dp) {
                val crew = s.friends?.crew
                val asked = s.friends?.battles.orEmpty().firstOrNull { it.state == CrewBattleState.INVITED }
                RowsCard(
                    listOf {
                        FitRow(
                            crew?.name ?: stringResource(Res.string.crew_title), Modifier.testTag(TestTags.OPEN_CREW), onClick = onOpenCrew,
                            remark = when {
                                asked != null -> stringResource(Res.string.battle_invited, asked.name)
                                crew != null -> crewWords(crew, s.units)
                                else -> stringResource(Res.string.crew_text)
                            },
                        )
                    },
                )
            }
            more()
            part(key = "privacy", top = 26.dp) { RowsCard(listOf { FitRow(stringResource(Res.string.privacy_title), Modifier.testTag(TestTags.OPEN_PRIVACY), onClick = onOpenPrivacy) }) }
        }
        part(key = "invite", top = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FitPrimaryButton(stringResource(Res.string.friends_invite), vm::invite, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_INVITE), enabled = !s.busy)
                FitSecondaryButton(stringResource(Res.string.people_find), onFindPeople, Modifier.fillMaxWidth().testTag(TestTags.FIND_PEOPLE))
                FitSecondaryButton(stringResource(Res.string.friends_have_code), { vm.adding(true) }, Modifier.fillMaxWidth().testTag(TestTags.FRIENDS_CODE))
                SmallNote(stringResource(Res.string.friends_note), Modifier.fillMaxWidth().padding(top = 6.dp), align = TextAlign.Center)
            }
        }
        if (alone) more()
    }

    s.invite?.let { invite ->
        val text = stringResource(Res.string.friends_share_link, ServerLinks.invite(invite.code))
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
    picked?.let { f ->
        val rival = s.friends?.rival?.id == f.id
        FitSheet(f.name, onDismiss = { picked = null }) {
            FitPrimaryButton(
                stringResource(if (rival) Res.string.friends_drop_rival else Res.string.friends_make_rival),
                { picked = null; vm.rival(f.id.takeIf { !rival }) }, Modifier.fillMaxWidth().testTag(TestTags.MAKE_RIVAL),
            )
            FitSecondaryButton(stringResource(Res.string.person_open), { picked = null; onOpenPerson(f.id) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.OPEN_PERSON), container = FitColors.Lifted)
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
internal fun DuelCard(r: RivalDto) = FitCard(Modifier.testTag(TestTags.DUEL)) {
    val gap = r.yourPoints - r.points
    val all = r.yourPoints + r.points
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

@Composable
internal fun Side(name: String, value: String, color: Color, align: Alignment.Horizontal) = Column(horizontalAlignment = align) {
    Text(value, style = MaterialTheme.typography.displayMedium, color = color)
    Text(name, Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
