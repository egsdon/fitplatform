package io.streethold.shared.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.streethold.contracts.api.friends.NoticeDto
import io.streethold.contracts.api.friends.NoticeKind
import io.streethold.designsystem.EmptyState
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitRow
import io.streethold.designsystem.FitSecondaryButton
import io.streethold.designsystem.RoundButton
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.part
import io.streethold.domain.NewsRepository
import io.streethold.domain.Outcome
import io.streethold.domain.PeopleRepository
import io.streethold.domain.ServerClock
import io.streethold.domain.userMessage
import io.streethold.shared.UiText
import io.streethold.shared.activities.ActivityFormat
import io.streethold.shared.home.HomeNews
import io.streethold.shared.reminders.AskAboutFollowers
import io.streethold.shared.reminders.words
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.friends_comments
import io.streethold.shared.resources.notices_new
import io.streethold.shared.resources.notices_none
import io.streethold.shared.resources.notices_none_text
import io.streethold.shared.resources.notices_title
import io.streethold.shared.resources.people_no
import io.streethold.shared.resources.people_yes
import io.streethold.shared.ui.BackButton
import io.streethold.shared.ui.PageTitle
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import io.streethold.shared.ui.loadingPart
import io.streethold.shared.ui.messagePart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

data class NoticesState(/** Null until they came. */ val notices: List<NoticeDto>? = null, val busy: Boolean = false, val error: String? = null)

/** What others did. Once shown, all of it counts as seen; what was new stays marked while the page is open. */
class NoticesViewModel(private val repo: NewsRepository, private val people: PeopleRepository, private val news: HomeNews) : ViewModel() {
    private val _state = MutableStateFlow(NoticesState())
    val state: StateFlow<NoticesState> = _state.asStateFlow()
    private val marked = mutableSetOf<String>()

    fun refresh() = act { load() }

    fun answer(id: String, yes: Boolean) = act {
        when (val r = people.answer(id, yes)) {
            is Outcome.Success -> load()
            is Outcome.Failure -> fail(r)
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private suspend fun load() {
        when (val r = repo.notices()) {
            is Outcome.Success -> {
                val all = r.value.notices
                marked += all.filter { it.new }.map { it.id }
                _state.update { it.copy(notices = all.map { n -> n.copy(new = n.id in marked) }) }
                val newest = all.firstOrNull { it.new } ?: return
                if (repo.noticesSeen(newest.at) is Outcome.Success) news.noticesSeen()
            }
            is Outcome.Failure -> fail(r)
        }
    }

    private fun fail(r: Outcome.Failure) = _state.update { it.copy(error = r.error.userMessage()) }

    private fun act(call: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            call()
            _state.update { it.copy(busy = false) }
        }
    }
}

/** The way to the notifications, with how many are new. */
@Composable
internal fun NoticesBell(onOpen: () -> Unit) {
    val unread by koinInject<HomeNews>().unread.collectAsStateWithLifecycle()
    val title = stringResource(Res.string.notices_title)
    val words = if (unread > 0) "$title, ${pluralStringResource(Res.plurals.notices_new, unread, unread)}" else title
    Box {
        RoundButton(FitIcons.Bell, words, onOpen, Modifier.testTag(TestTags.NOTICES))
        if (unread > 0) Badge(
            Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).testTag(TestTags.NOTICES_NEW).clearAndSetSemantics { },
            containerColor = FitColors.Accent, contentColor = FitColors.OnAccent,
        ) { Text(if (unread > MOST_SHOWN) "$MOST_SHOWN+" else "$unread") }
    }
}

private const val MOST_SHOWN = 9

@Composable
fun NoticesScreen(onBack: () -> Unit, onOpenPerson: (String) -> Unit, onOpenRun: (String) -> Unit) {
    val vm = koinViewModel<NoticesViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val friends = koinViewModel<FriendsViewModel>()
    val f by friends.state.collectAsStateWithLifecycle()
    // The run whose comments are open.
    var talk by rememberSaveable { mutableStateOf<String?>(null) }
    val zone = remember { TimeZone.currentSystemDefault() }
    val now = remember(s.notices) { ServerClock.now() }
    AskAboutFollowers()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        friends.refresh()
        onPauseOrDispose { }
    }
    FitPage(
        sky = true, top = { SkyTop(room = 72.dp) },
        bar = {
            BackButton(onBack)
            PageTitle(stringResource(Res.string.notices_title))
        },
        refreshing = s.busy && s.notices != null, onRefresh = vm::refresh,
    ) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        val notices = s.notices
        when {
            notices == null -> if (s.busy) loadingPart()
            notices.isEmpty() -> part(key = "none", top = 26.dp) { EmptyState(FitIcons.Bell, stringResource(Res.string.notices_none), stringResource(Res.string.notices_none_text)) }
            else -> part(key = "notices") {
                RowsCard(
                    notices.map { n ->
                        @Composable {
                            NoticeRow(n, ActivityFormat.feedTime(n.at, null, zone, now).resolve(), s.busy, vm::answer) {
                                val run = n.run
                                when {
                                    run == null || n.kind == NoticeKind.REPLY && f.friends?.runs?.none { it.id == run } != false -> onOpenPerson(n.person.id)
                                    n.kind == NoticeKind.LIKE || f.friends == null -> onOpenRun(run)
                                    else -> talk = run
                                }
                            }
                        }
                    },
                    Modifier.testTag(TestTags.NOTICES_LIST),
                )
            }
        }
    }
    talk?.let { run ->
        val theirs = f.friends?.runs?.firstOrNull { it.id == run }
        val said = theirs?.comments ?: f.friends?.cheers?.firstOrNull { it.id == run }?.comments.orEmpty()
        CommentsSheet(run, theirs?.name ?: stringResource(Res.string.friends_comments), said, own = theirs == null, f, friends) { talk = null }
    }
}

@Composable
private fun NoticeRow(n: NoticeDto, time: String, busy: Boolean, onAnswer: (String, Boolean) -> Unit, onOpen: () -> Unit) {
    val new = pluralStringResource(Res.plurals.notices_new, 1, 1)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(n.person.id, n.person.name, n.person.photo, 40.dp)
            FitRow(
                n.words().resolve(), Modifier.weight(1f), remark = listOfNotNull(n.text, time).joinToString("\n"), onClick = onOpen,
                trailing = { if (n.new) Box(Modifier.size(9.dp).background(FitColors.Accent, CircleShape).semantics { contentDescription = new }) },
            )
        }
        if (n.kind == NoticeKind.ASK) Row(Modifier.padding(start = 52.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitSecondaryButton(stringResource(Res.string.people_no), { onAnswer(n.person.id, false) }, enabled = !busy, container = FitColors.Lifted)
            FitSecondaryButton(stringResource(Res.string.people_yes), { onAnswer(n.person.id, true) }, Modifier.testTag(TestTags.FOLLOWER_YES), enabled = !busy, container = FitColors.Lifted)
        }
    }
}
