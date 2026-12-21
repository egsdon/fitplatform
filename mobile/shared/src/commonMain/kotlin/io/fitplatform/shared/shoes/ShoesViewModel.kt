package io.fitplatform.shared.shoes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ShoeRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShoesState(
    val shoes: List<ShoeDto> = emptyList(),
    val busy: Boolean = false,
    /** What went wrong with the last change; reading the list offline isn't an error, the saved one shows. */
    val error: String? = null,
) {
    val inUse: List<ShoeDto> get() = shoes.filterNot { it.retired }
    val retired: List<ShoeDto> get() = shoes.filter { it.retired }
}

/** Profile's shoes: the saved list at once, then the server's; each change answers with the new list. */
class ShoesViewModel(private val repo: ShoeRepository) : ViewModel() {
    private val _state = MutableStateFlow(ShoesState())
    val state: StateFlow<ShoesState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repo.cached()?.let { saved -> _state.update { it.copy(shoes = saved) } }
            (repo.refresh() as? Outcome.Success)?.let { r -> _state.update { it.copy(shoes = r.value) } }
        }
    }

    fun add(name: String, startDistanceM: Double) = run { repo.add(name.trim(), startDistanceM) }

    fun makeDefault(id: String) = run { repo.change(id, ShoeChangeRequest(isDefault = true)) }

    fun retire(id: String, retired: Boolean) = run { repo.change(id, ShoeChangeRequest(retired = retired)) }

    fun delete(id: String) = run { repo.delete(id) }

    private fun run(change: suspend () -> Outcome<List<ShoeDto>>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = change()
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(shoes = r.value, busy = false)
                    is Outcome.Failure -> s.copy(busy = false, error = (r.error as? AppError.Validation)?.fieldErrors?.values?.firstOrNull() ?: r.error.userMessage())
                }
            }
        }
    }

    companion object {
        /** Long enough for "Nike Pegasus 41 (blue)", short enough for one row. */
        const val MAX_NAME = 60
    }
}
