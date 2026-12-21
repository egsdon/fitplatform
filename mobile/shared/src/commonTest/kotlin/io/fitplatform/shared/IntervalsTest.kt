package io.fitplatform.shared

import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.profile.IntervalsNote
import io.fitplatform.shared.profile.IntervalsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class IntervalsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    private val open = mutableListOf<IntervalsViewModel>()
    private fun viewModel(repo: IntervalsRepository) = IntervalsViewModel(repo).also { open += it }

    @AfterTest
    fun tearDown() {
        open.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private val off = IntervalsDto(available = true, connected = false)
    private val on = IntervalsDto(available = true, connected = true, athleteName = "Robin", upcoming = 5)

    private class FakeIntervals(var status: IntervalsDto, var answer: Outcome<IntervalsDto>? = null) : IntervalsRepository {
        val keys = mutableListOf<String>()
        var disconnects = 0
        override suspend fun status() = Outcome.Success(status)
        override suspend fun connect(apiKey: String): Outcome<IntervalsDto> {
            keys += apiKey
            return answer ?: Outcome.Success(status)
        }
        override suspend fun disconnect(): Outcome<Unit> {
            disconnects++
            return Outcome.Success(Unit)
        }
    }

    @Test
    fun connectingSendsTheKeyOnceAndClosesTheSheet() {
        val repo = FakeIntervals(off)
        val vm = viewModel(repo)
        vm.refresh()
        assertEquals(off, vm.state.value.status)

        vm.openSheet()
        vm.connect()
        assertTrue(repo.keys.isEmpty(), "nothing pasted, nothing sent")

        repo.answer = Outcome.Success(on)
        vm.keyChanged("  abc123  ")
        vm.connect()
        assertEquals(listOf("abc123"), repo.keys)
        val s = vm.state.value
        assertEquals(on, s.status)
        assertEquals("", s.key, "not kept")
        assertTrue(s.justConnected)
        assertEquals(IntervalsNote.Connected, s.note)

        vm.sheetClosed()
        assertFalse(vm.state.value.sheetOpen)
        assertFalse(vm.state.value.justConnected)
    }

    @Test
    fun aRefusedKeySaysWhyUnderTheField() {
        val repo = FakeIntervals(off, Outcome.Failure(AppError.Server(400, "intervals.icu didn't accept this key. Copy it again.")))
        val vm = viewModel(repo)
        vm.keyChanged("wrong")
        vm.connect()
        assertEquals("intervals.icu didn't accept this key. Copy it again.", vm.state.value.keyError)
        assertEquals("wrong", vm.state.value.key, "kept to correct")

        repo.answer = Outcome.Failure(AppError.Validation(mapOf("apiKey" to "Paste the API key from intervals.icu's settings"), "Validation failed"))
        vm.connect()
        assertEquals("Paste the API key from intervals.icu's settings", vm.state.value.keyError)
        vm.keyChanged("wrong2")
        assertNull(vm.state.value.keyError)

        vm.sheetClosed()
        assertEquals("", vm.state.value.key, "closing the sheet forgets what was pasted")
    }

    @Test
    fun disconnectingAsksFirst() {
        val repo = FakeIntervals(on)
        val vm = viewModel(repo)
        vm.refresh()
        vm.askDisconnect()
        assertTrue(vm.state.value.confirmDisconnect)
        vm.cancelDisconnect()
        assertEquals(0, repo.disconnects)

        vm.askDisconnect()
        repo.status = off
        vm.disconnect()
        assertEquals(1, repo.disconnects)
        assertEquals(IntervalsNote.Disconnected, vm.state.value.note)
        assertFalse(vm.state.value.confirmDisconnect)
        assertEquals(off, vm.state.value.status, "read again")
    }
}
