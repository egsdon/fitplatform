package io.fitplatform.shared

import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.calendar.GarminSendingViewModel
import io.fitplatform.shared.profile.IntervalsViewModel
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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
        val asked = mutableListOf<String>()
        override val known = MutableStateFlow<IntervalsDto?>(null)
        override suspend fun status() = Outcome.Success(status).also { known.value = status }
        var checks = 0
        override suspend fun check() = Outcome.Success(status).also { checks++; known.value = status }
        override suspend fun sendPlan(id: String, send: Boolean): Outcome<IntervalsDto> {
            asked += "plan $id $send"
            return answer ?: Outcome.Success(status.copy(plans = if (send) listOf(id) else emptyList()))
        }
        override suspend fun sendWorkout(id: String, send: Boolean): Outcome<IntervalsDto> {
            asked += "workout $id $send"
            return answer ?: Outcome.Success(status.copy(workouts = if (send) listOf(id) else emptyList()))
        }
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
    fun aPlanGoesOnlyWhenAskedAndComesOffAgain() {
        val repo = FakeIntervals(on)
        val vm = GarminSendingViewModel(repo)
        assertTrue(vm.state.value.connected)
        assertFalse(vm.state.value.asking)
        assertFalse(vm.state.value.sent("p1"))
        assertTrue(repo.asked.isEmpty(), "nothing by itself")

        vm.plan("p1", true)
        assertTrue(vm.state.value.sent("p1"))
        assertFalse(vm.state.value.sent("p2"))
        vm.plan("p1", false)
        assertFalse(vm.state.value.sent("p1"))
        assertEquals(listOf("plan p1 true", "plan p1 false"), repo.asked)
        vm.viewModelScope.cancel()
    }

    @Test
    fun aSendThatFailsSaysWhy() {
        val repo = FakeIntervals(on, Outcome.Failure(AppError.Network))
        val vm = GarminSendingViewModel(repo)
        vm.workout("w1", true)
        assertNotNull(vm.state.value.error)
        assertFalse(vm.state.value.busy)
        // The server kept the choice, but intervals.icu didn't take it yet.
        repo.answer = Outcome.Success(on.copy(workouts = listOf("w1"), lastError = "Try later"))
        vm.workout("w1", true)
        assertEquals("Try later", vm.state.value.error)
        vm.dismissError()
        assertEquals(null, vm.state.value.error)
        vm.viewModelScope.cancel()
    }

    @Test
    fun theSetupGoesStepByStepAndSeesTheLastOneByItself() {
        val repo = FakeIntervals(off)
        val vm = viewModel(repo)
        vm.check()
        assertEquals(off, vm.state.value.status)
        assertEquals(0, repo.checks, "not connected: nothing to ask")
        vm.connect()
        assertTrue(repo.keys.isEmpty(), "nothing pasted, nothing sent")

        repo.status = on.copy(garminUpload = false)
        vm.keyChanged("  abc123  ")
        vm.connect()
        assertEquals(listOf("abc123"), repo.keys)
        assertEquals("", vm.state.value.key, "not kept")
        assertTrue(vm.state.value.connected)
        assertFalse(vm.state.value.ready)
        val sending = GarminSendingViewModel(repo)
        assertTrue(sending.state.value.blocked)

        // Ticked at intervals.icu, and back.
        repo.status = on.copy(garminUpload = true)
        vm.check()
        assertTrue(vm.state.value.ready)
        assertFalse(sending.state.value.blocked, "every page hears it")
        sending.viewModelScope.cancel()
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
        assertNull(vm.state.value.error)
        assertFalse(vm.state.value.confirmDisconnect)
        assertEquals(off, vm.state.value.status, "read again")
    }
}
