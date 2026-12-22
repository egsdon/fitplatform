package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanNews
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.advice_done
import io.fitplatform.shared.resources.break_ended
import io.fitplatform.shared.resources.break_started
import io.fitplatform.shared.uiText
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class AdviceUiState(
    val news: PlanNews = PlanNews(),
    val busy: Boolean = false,
    /** Counts the changes made to the plan here: the screen fetches its calendar again after each. */
    val changed: Int = 0,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
)

/** What the plan suggests changing, and breaks from it, for Home and Plan. Asked for anew each time: it is about now. */
class AdviceViewModel(private val training: TrainingRepository) : ViewModel() {
    private val _state = MutableStateFlow(AdviceUiState())
    val state: StateFlow<AdviceUiState> = _state.asStateFlow()
    private var reading: Job? = null

    /** Offline or failing, what was suggested stays: answering it then says why it can't. */
    fun refresh() {
        if (_state.value.busy) return
        reading?.cancel()
        reading = viewModelScope.launch {
            (training.planNews() as? Outcome.Success)?.let { r -> _state.update { it.copy(news = r.value) } }
        }
    }

    fun answer(accept: Boolean) {
        val id = _state.value.news.advice?.id ?: return
        change(if (accept) uiText(Res.string.advice_done) else null) {
            when (val r = training.answerAdvice(id, accept)) {
                is Outcome.Success -> {
                    _state.update { it.copy(news = r.value) }
                    null
                }
                is Outcome.Failure -> r
            }
        }
    }

    fun startBreak(reason: BreakReason, from: LocalDate, to: LocalDate) =
        change(uiText(Res.string.break_started)) { training.startBreak(reason, from, to) as? Outcome.Failure }

    fun endBreak(today: LocalDate) {
        val b = _state.value.news.currentBreak ?: return
        change(uiText(if (b.from > today) Res.string.advice_done else Res.string.break_ended)) { training.endBreak(b.id) as? Outcome.Failure }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /** [call] gives back what went wrong, if anything. Either way the news is read again: a refusal means it was old. */
    private fun change(done: UiText?, call: suspend () -> Outcome.Failure?) {
        if (_state.value.busy) return
        reading?.cancel()
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val failure = call()
            val news = (training.planNews() as? Outcome.Success)?.value
            _state.update {
                it.copy(
                    busy = false,
                    news = news ?: it.news,
                    changed = it.changed + 1,
                    message = if (failure != null) UiText.Plain(failure.error.userMessage()) else done,
                    messageIsError = failure != null,
                )
            }
        }
    }
}
