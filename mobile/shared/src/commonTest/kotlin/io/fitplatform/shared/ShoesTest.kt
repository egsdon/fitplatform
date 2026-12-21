package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ShoeRepository
import io.fitplatform.shared.shoes.ShoesViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ShoesTest {
    private class FakeShoes(var saved: List<ShoeDto>?, var server: List<ShoeDto>) : ShoeRepository {
        val calls = mutableListOf<String>()
        var fail: AppError? = null
        override suspend fun cached() = saved
        override suspend fun refresh(): Outcome<List<ShoeDto>> = fail?.let { Outcome.Failure(it) } ?: Outcome.Success(server).also { saved = server }
        override suspend fun add(name: String, startDistanceM: Double): Outcome<List<ShoeDto>> {
            calls += "add $name $startDistanceM"
            fail?.let { return Outcome.Failure(it) }
            server = server + shoe("new", name, startDistanceM)
            return refresh()
        }
        override suspend fun change(id: String, change: ShoeChangeRequest): Outcome<List<ShoeDto>> {
            calls += "change $id $change"
            server = server.map { s ->
                when {
                    change.isDefault == true -> s.copy(isDefault = s.id == id)
                    s.id == id && change.retired != null -> s.copy(retired = change.retired!!, isDefault = s.isDefault && change.retired != true)
                    else -> s
                }
            }
            return refresh()
        }
        override suspend fun delete(id: String): Outcome<List<ShoeDto>> {
            calls += "delete $id"
            server = server.filterNot { it.id == id }
            return refresh()
        }
        override suspend fun setOnActivity(activityId: String, shoeId: String?): Outcome<ActivityShoeDto?> = Outcome.Success(null)
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theSavedListShowsFirstThenEachChangeAnswersWithTheNewOne() = runTest {
        val a = shoe("a", "Pegasus", 0.0, distance = 412_000.0, isDefault = true)
        val b = shoe("b", "Old pair", 0.0, retired = true)
        val repo = FakeShoes(saved = listOf(a), server = listOf(a, b))
        val vm = ShoesViewModel(repo)
        assertEquals(listOf("a"), vm.state.value.inUse.map { it.id })
        assertEquals(listOf("b"), vm.state.value.retired.map { it.id }, "the server's list replaced the saved one")

        vm.add("  Trail  ", 120_000.0)
        assertEquals("add Trail 120000.0", repo.calls.last(), "the name is trimmed")
        vm.makeDefault("new")
        assertEquals(listOf("new"), vm.state.value.shoes.filter { it.isDefault }.map { it.id })
        vm.retire("new", true)
        assertEquals(listOf("b", "new"), vm.state.value.retired.map { it.id })
        vm.delete("b")
        assertEquals(listOf("a", "new"), vm.state.value.shoes.map { it.id })
    }

    @Test
    fun aRefusedChangeSaysWhyAndKeepsTheList() = runTest {
        val a = shoe("a", "Pegasus", 0.0)
        val repo = FakeShoes(saved = null, server = listOf(a))
        val vm = ShoesViewModel(repo)
        repo.fail = AppError.Validation(mapOf("name" to "Use 1 to 60 characters."))
        vm.add("x", 0.0)
        assertEquals("Use 1 to 60 characters.", vm.state.value.error)
        assertEquals(listOf("a"), vm.state.value.shoes.map { it.id })
        assertEquals(false, vm.state.value.busy)
    }

    private companion object {
        fun shoe(id: String, name: String, start: Double, distance: Double = start, isDefault: Boolean = false, retired: Boolean = false) =
            ShoeDto(id, name, start, distance, 0, isDefault, retired, LocalDate(2026, 12, 21))
    }
}
