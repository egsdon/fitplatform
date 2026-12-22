package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.calendar.PlansViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PlanHistoryTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val training = FakeTraining().apply {
        allPlans = listOf(planSummary, planSummary.copy(id = "draft", status = PlanStatus.DRAFT), planSummary.copy(id = "old", status = PlanStatus.ABANDONED), planSummary.copy(id = "done", status = PlanStatus.COMPLETED))
    }

    @Test
    fun plansThatAreOverAreApartAndCanBeDeleted() = runTest {
        val vm = PlansViewModel(training)
        vm.load()
        assertEquals(listOf("plan", "draft"), vm.state.value.open.map { it.id })
        assertEquals(listOf("old", "done"), vm.state.value.past.map { it.id })
        vm.delete("old")
        assertEquals(listOf("deletePast old"), training.calls)
        assertEquals(listOf("done"), vm.state.value.past.map { it.id })
    }

    @Test
    fun oneThatCouldNotBeDeletedComesBack() = runTest {
        val vm = PlansViewModel(training)
        vm.load()
        training.deleting = Outcome.Failure(AppError.Network)
        vm.delete("old")
        assertEquals(listOf("old", "done"), vm.state.value.past.map { it.id })
        assertNotNull(vm.state.value.message)
    }
}
