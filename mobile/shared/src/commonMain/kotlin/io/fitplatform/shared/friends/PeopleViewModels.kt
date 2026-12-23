package io.fitplatform.shared.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PersonRowDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.domain.CrashSettings
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.reminders.FollowNews
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FindPeopleState(
    val name: String = "",
    /** Null until something was looked for. */
    val found: List<PersonRowDto>? = null,
    val requests: List<PersonRowDto> = emptyList(),
    val privacy: PrivacyDto? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Finding people by name, and answering those who ask to follow you. */
class FindPeopleViewModel(private val repo: PeopleRepository, private val news: FollowNews? = null) : ViewModel() {
    private val _state = MutableStateFlow(FindPeopleState())
    val state: StateFlow<FindPeopleState> = _state.asStateFlow()
    private var looking: Job? = null

    fun refresh() {
        viewModelScope.launch {
            val r = repo.requests()
            if (r is Outcome.Success) news?.seenInApp(r.value.people)
            result(r) { copy(requests = it.people) }
        }
        viewModelScope.launch { result(repo.privacy()) { copy(privacy = it) } }
        if (_state.value.found != null) look(wait = false)
    }

    fun name(v: String) {
        _state.update { it.copy(name = v.take(PeopleDto.MAX_NAME), error = null) }
        look(wait = true)
    }

    /** Once the typing rests, so not every letter is asked for. */
    private fun look(wait: Boolean) {
        looking?.cancel()
        val name = _state.value.name.trim()
        if (name.length < PeopleDto.MIN_NAME) {
            _state.update { it.copy(found = null) }
            return
        }
        looking = viewModelScope.launch {
            if (wait) delay(TYPING_MS)
            result(repo.find(name)) { copy(found = it.people) }
        }
    }

    fun follow(id: String) = act { result(repo.follow(id)) { now -> copy(found = found?.map { if (it.id == id) now.person else it }) } }

    fun answer(id: String, yes: Boolean) = act { result(repo.answer(id, yes)) { copy(requests = it.people) } }

    fun findable() {
        val p = _state.value.privacy ?: return
        act { result(repo.changePrivacy(p.copy(findable = !p.findable))) { copy(privacy = it) } }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun act(call: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            call()
            _state.update { it.copy(busy = false) }
        }
    }

    private fun <T> result(r: Outcome<T>, done: FindPeopleState.(T) -> FindPeopleState) = _state.update {
        when (r) {
            is Outcome.Success -> it.done(r.value)
            is Outcome.Failure -> it.copy(error = r.error.userMessage())
        }
    }

    private companion object {
        const val TYPING_MS = 350L
    }
}

data class PersonState(val page: PersonDto? = null, val units: UnitSystem = UnitSystem.METRIC, val busy: Boolean = false, val error: String? = null)

/** One person's page. */
class PersonViewModel(private val id: String, private val repo: PeopleRepository, profiles: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(PersonState())
    val state: StateFlow<PersonState> = _state.asStateFlow()

    init {
        viewModelScope.launch { profiles.observe().collect { p -> if (p != null) _state.update { it.copy(units = p.unitSystem) } } }
    }

    fun refresh() = ask { person(id) }
    fun follow() = ask { follow(id) }
    fun unfollow() = ask { unfollow(id) }
    fun removeFollower() = ask { removeFollower(id) }

    fun answer(yes: Boolean) = ask {
        when (val r = answer(id, yes)) {
            is Outcome.Success -> person(id)
            is Outcome.Failure -> r
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun ask(call: suspend PeopleRepository.() -> Outcome<PersonDto>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = repo.call()
            _state.update {
                when (r) {
                    is Outcome.Success -> it.copy(busy = false, page = r.value)
                    is Outcome.Failure -> it.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }
}

data class PeopleListState(val people: List<PersonRowDto>? = null, val busy: Boolean = false, val error: String? = null)

/** Who follows someone, or whom they follow. */
class PeopleListViewModel(private val id: String, private val followers: Boolean, private val repo: PeopleRepository) : ViewModel() {
    private val _state = MutableStateFlow(PeopleListState())
    val state: StateFlow<PeopleListState> = _state.asStateFlow()

    fun refresh() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = if (followers) repo.followers(id) else repo.following(id)
            _state.update {
                when (r) {
                    is Outcome.Success -> it.copy(busy = false, people = r.value.people)
                    is Outcome.Failure -> it.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }

    fun follow(who: String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = repo.follow(who)
            _state.update { s ->
                when (r) {
                    is Outcome.Success -> s.copy(busy = false, people = s.people?.map { if (it.id == who) r.value.person else it })
                    is Outcome.Failure -> s.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}

data class PrivacyState(val privacy: PrivacyDto? = null, val crashes: Boolean = true, val busy: Boolean = false, val error: String? = null)

class PrivacyViewModel(private val repo: PeopleRepository, private val crashes: CrashSettings) : ViewModel() {
    private val _state = MutableStateFlow(PrivacyState(crashes = crashes.send))
    val state: StateFlow<PrivacyState> = _state.asStateFlow()

    fun refresh() = ask { privacy() }
    fun change(privacy: PrivacyDto) = ask { changePrivacy(privacy) }

    fun sendCrashes(on: Boolean) {
        crashes.send = on
        _state.update { it.copy(crashes = on) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun ask(call: suspend PeopleRepository.() -> Outcome<PrivacyDto>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = repo.call()
            _state.update {
                when (r) {
                    is Outcome.Success -> it.copy(busy = false, privacy = r.value)
                    is Outcome.Failure -> it.copy(busy = false, error = r.error.userMessage())
                }
            }
        }
    }
}
