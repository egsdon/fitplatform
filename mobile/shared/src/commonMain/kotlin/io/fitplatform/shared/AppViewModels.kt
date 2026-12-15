package io.fitplatform.shared

import androidx.lifecycle.ViewModel
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.PreferencesRepository
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.ThemeMode
import kotlinx.coroutines.flow.StateFlow

class AppViewModel(auth: AuthRepository, preferences: PreferencesRepository) : ViewModel() {
    val session: StateFlow<SessionState> = auth.session
    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
}
