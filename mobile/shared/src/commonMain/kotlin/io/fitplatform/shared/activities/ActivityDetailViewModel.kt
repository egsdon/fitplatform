package io.fitplatform.shared.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activity_deleted
import io.fitplatform.shared.resources.activity_offline_nothing
import io.fitplatform.shared.resources.activity_offline_saved
import io.fitplatform.shared.resources.activity_offline_summary_only
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivityDetailUiState(
    /** The list entry: enough for the header and the main stats before the detail arrives. */
    val summary: ActivitySummary? = null,
    val detail: ActivityDetail? = null,
    val charts: ChartData? = null,
    /** True until the saved copy has been read; then whatever is known is shown while [refreshing]. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val timezone: String? = null,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** The activity no longer exists (deleted, possibly on another device). */
    val deleted: Boolean = false,
)

class ActivityDetailViewModel(
    private val id: String,
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ActivityDetailUiState())
    val state: StateFlow<ActivityDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(units = p.unitSystem, timezone = p.timezone) }
            }
        }
        viewModelScope.launch {
            // The saved copy first, so the screen opens instantly and offline; then the server's.
            val summary = activities.cachedSummary(id)
            val saved = activities.cachedDetail(id)
            _state.update { it.copy(summary = saved?.detail?.summary ?: summary, loading = false).with(saved) }
            refresh()
        }
    }

    /** On open and on pull-to-refresh. */
    fun refresh() {
        if (_state.value.refreshing || _state.value.deleted) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = activities.refreshDetail(id)
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(
                        summary = result.value.detail.summary,
                        refreshing = false,
                        message = null,
                    ).with(result.value)
                    is Outcome.Failure -> when (result.error) {
                        AppError.NotFound -> s.copy(refreshing = false, deleted = true, message = DELETED, messageIsError = true)
                        AppError.Network -> s.copy(
                            refreshing = false,
                            message = when {
                                s.detail != null -> OFFLINE_SAVED
                                s.summary != null -> OFFLINE_SUMMARY_ONLY
                                else -> OFFLINE_NOTHING
                            },
                            messageIsError = s.detail == null,
                        )
                        else -> s.copy(refreshing = false, message = UiText.Plain(result.error.userMessage()), messageIsError = true)
                    }
                }
            }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun ActivityDetailUiState.with(bundle: ActivityDetailBundle?): ActivityDetailUiState {
        if (bundle == null) return this
        val charts = bundle.streams?.let { Charts.build(it, bundle.detail.summary.sport) }
        return copy(detail = bundle.detail, charts = charts)
    }

    companion object {
        val OFFLINE_SAVED: UiText = uiText(Res.string.activity_offline_saved)
        val OFFLINE_SUMMARY_ONLY: UiText = uiText(Res.string.activity_offline_summary_only)
        val OFFLINE_NOTHING: UiText = uiText(Res.string.activity_offline_nothing)
        val DELETED: UiText = uiText(Res.string.activity_deleted)
    }
}
