package io.fitplatform.shared.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.calendar.GoalTile
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.units_imperial
import io.fitplatform.shared.resources.units_metric
import io.fitplatform.shared.resources.welcome_begin
import io.fitplatform.shared.resources.welcome_begin_text
import io.fitplatform.shared.resources.welcome_compete
import io.fitplatform.shared.resources.welcome_compete_text
import io.fitplatform.shared.resources.welcome_fitter
import io.fitplatform.shared.resources.welcome_fitter_text
import io.fitplatform.shared.resources.welcome_go
import io.fitplatform.shared.resources.welcome_line
import io.fitplatform.shared.resources.welcome_race
import io.fitplatform.shared.resources.welcome_race_text
import io.fitplatform.shared.resources.welcome_title
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** What a new account is here for, and where that leads: a [plan] to make, or the pages about points. */
enum class WelcomeChoice(val title: StringResource, val line: StringResource, val plan: Boolean, val goal: TrainingGoal? = null) {
    BEGIN(Res.string.welcome_begin, Res.string.welcome_begin_text, plan = true, goal = TrainingGoal.FIRST_FIVE_K),
    FITTER(Res.string.welcome_fitter, Res.string.welcome_fitter_text, plan = true, goal = TrainingGoal.GENERAL_FITNESS),
    /** Which race is the plan's own first question. */
    RACE(Res.string.welcome_race, Res.string.welcome_race_text, plan = true),
    COMPETE(Res.string.welcome_compete, Res.string.welcome_compete_text, plan = false),
}

/** Whether a new account is still to be welcomed, and what it chose until the app has gone there. */
class WelcomeBook(private val settings: ReminderSettings) {
    private val _due = MutableStateFlow(settings.welcomeDue())
    val due: StateFlow<Boolean> = _due.asStateFlow()
    private var chosen: WelcomeChoice? = null

    fun expect(due: Boolean) {
        settings.setWelcomeDue(due)
        _due.value = due
    }

    fun choose(choice: WelcomeChoice) {
        chosen = choice
        expect(false)
    }

    /** Once: the page it leads to opens a single time. */
    fun take(): WelcomeChoice? = chosen.also { chosen = null }
}

class WelcomeViewModel(private val book: WelcomeBook, private val profiles: ProfileRepository) : ViewModel() {
    val name: StateFlow<String> = profiles.observe().map { it?.displayName.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    init {
        viewModelScope.launch { profiles.refresh() }
    }

    fun go(choice: WelcomeChoice, units: UnitSystem, scope: CoroutineScope) {
        // Not this page's scope: it is gone by the time the server answers.
        scope.launch {
            val p = (profiles.refresh() as? Outcome.Success)?.value ?: return@launch
            if (p.unitSystem != units) profiles.update(p.toDraft().copy(unitSystem = units), p.version)
        }
        book.choose(choice)
    }
}

/** The first page of a new account: one question, and kilometres or miles. */
@Composable
fun WelcomeScreen(scope: CoroutineScope) {
    val vm = koinViewModel<WelcomeViewModel>()
    val name by vm.name.collectAsStateWithLifecycle()
    var choice by rememberSaveable { mutableStateOf(WelcomeChoice.BEGIN) }
    var units by rememberSaveable { mutableStateOf(UnitSystem.METRIC) }
    FitPage(
        sky = true,
        top = {
            SkyTop(hills = SkyHills.plain(), room = 150.dp) {
                SkyTitle(stringResource(Res.string.welcome_title, name.substringBefore(' ')).trimEnd(',', ' '))
                SkyLineText(stringResource(Res.string.welcome_line))
            }
        },
        bar = {},
    ) {
        part(key = "choices") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WelcomeChoice.entries.forEach { c ->
                    GoalTile(stringResource(c.title), stringResource(c.line), c == choice, Modifier.fillMaxWidth().testTag(TestTags.welcome(c.name))) { choice = c }
                }
            }
        }
        part(key = "units", top = 18.dp) {
            FitSegments(
                listOf(UnitSystem.METRIC to stringResource(Res.string.units_metric), UnitSystem.IMPERIAL to stringResource(Res.string.units_imperial)),
                units, { units = it }, container = FitColors.Top,
            )
        }
        part(key = "go", top = 22.dp) {
            FitPrimaryButton(stringResource(Res.string.welcome_go), { vm.go(choice, units, scope) }, Modifier.fillMaxWidth().testTag(TestTags.WELCOME_GO))
        }
    }
}
