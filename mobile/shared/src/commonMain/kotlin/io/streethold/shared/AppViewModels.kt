package io.streethold.shared

import androidx.lifecycle.ViewModel
import io.streethold.domain.AuthRepository
import io.streethold.domain.SessionState
import kotlinx.coroutines.flow.StateFlow

class AppViewModel(auth: AuthRepository) : ViewModel() {
    val session: StateFlow<SessionState> = auth.session
}
