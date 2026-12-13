package io.fitplatform.shared

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.PreferencesRepository
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(auth: AuthRepository, preferences: PreferencesRepository) : ViewModel() {
    val session: StateFlow<SessionState> = auth.session
    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
}

/** Home shows the cached profile immediately and refreshes it in the background. */
class HomeViewModel(private val profiles: ProfileRepository) : ViewModel() {
    val profile: StateFlow<Profile?> =
        profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() {
        viewModelScope.launch { profiles.refresh() }
    }
}
