package io.fitplatform.designsystem

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PullTest {
    private val pull = Pull()

    @Test
    fun theSpinnerStaysUntilWhatWasPulledForIsThere() = runTest {
        val busy = MutableStateFlow(false)
        assertFalse(pull.waiting, "nobody pulled")
        pull.pulled()
        launch { pull.putAway(busy) }
        runCurrent()
        busy.value = true
        advanceTimeBy(20_000)
        assertTrue(pull.waiting, "still fetching")
        busy.value = false
        runCurrent()
        assertFalse(pull.waiting, "it is there")
    }

    @Test
    fun aPullOnAPageAlreadyFetchingWaitsForThat() = runTest {
        val busy = MutableStateFlow(true)
        pull.pulled()
        launch { pull.putAway(busy) }
        advanceTimeBy(5_000)
        assertTrue(pull.waiting)
        busy.value = false
        runCurrent()
        assertFalse(pull.waiting)
    }

    @Test
    fun aPageWithNothingToFetchDoesNotKeepSpinning() = runTest {
        pull.pulled()
        launch { pull.putAway(MutableStateFlow(false)) }
        advanceTimeBy(1_000)
        assertFalse(pull.waiting)
    }
}
