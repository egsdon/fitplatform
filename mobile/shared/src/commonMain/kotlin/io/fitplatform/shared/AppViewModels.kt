package io.fitplatform.shared

import androidx.lifecycle.ViewModel
import io.fitplatform.domain.AuthRepository
import io.fitplatform.domain.SessionState
import kotlinx.coroutines.flow.StateFlow

class AppViewModel(auth: AuthRepository) : ViewModel() {
    val session: StateFlow<SessionState> = auth.session
}
