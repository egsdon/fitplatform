package io.fitplatform.shared

import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.IntegrationCapabilitiesDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.profile.GarminNote
import io.fitplatform.shared.profile.GarminStatus
import io.fitplatform.shared.profile.GarminViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class GarminTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    /** Closed after each test: one left open would take the next test's link. */
    private val open = mutableListOf<GarminViewModel>()
    private fun viewModel(repo: IntegrationRepository) = GarminViewModel(repo).also { open += it }

    @AfterTest
    fun tearDown() {
        open.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private val own = IntegrationDto(
        IntegrationProvider.GARMIN, configured = true, status = IntegrationStatus.CONNECTED, accessTier = AccessTier.PERSONAL,
        capabilities = IntegrationCapabilitiesDto(activityImport = true, workoutPublish = false),
    )

    private fun home(garmin: IntegrationDto?) = GarminStatus.home(garmin, TimeZone.of("Europe/Belgrade"), LocalDate(2026, 12, 20)).english()

    @Test
    fun homeSaysWhatGarminDoes() {
        assertEquals("Activities from your watch", home(null))
        assertEquals("Not set up on this server yet. Meanwhile, import .FIT files from Activities.", home(own.copy(configured = false, status = IntegrationStatus.NOT_CONNECTED)))
        assertEquals("Not connected. Connect it in Profile.", home(own.copy(status = IntegrationStatus.NOT_CONNECTED)))
        assertEquals("Garmin needs connecting again.", home(own.copy(status = IntegrationStatus.NEEDS_REAUTH)))
        assertEquals("New activities from your watch arrive by themselves.", home(own))
        val checked = own.copy(lastSuccessfulSyncAt = Instant.parse("2026-12-20T13:05:00Z"))
        assertEquals("New activities from your watch arrive by themselves. Last checked: Today · 14:05.", home(checked))
        assertEquals("Garmin didn't answer. Last checked: Today · 14:05.", home(checked.copy(lastError = "Garmin didn't answer.")))
        assertEquals(
            "Nothing comes through Garmin yet: automatic import arrives with Garmin's API. Keep importing .FIT files meanwhile.",
            home(own.copy(capabilities = IntegrationCapabilitiesDto(activityImport = false, workoutPublish = false))),
        )
    }

    private class FakeIntegrations(var connection: IntegrationDto, val link: String) : IntegrationRepository {
        override suspend fun garmin() = Outcome.Success(connection)
        override suspend fun startGarminConnect() = Outcome.Success(link)
        override suspend fun disconnectGarmin(): Outcome<Unit> = error("unused")
    }

    @Test
    fun aServerWithItsOwnersKeyConnectsWithoutABrowser() = runTest {
        val repo = FakeIntegrations(own, "fitplatform://integrations/garmin?result=connected")
        val vm = viewModel(repo)
        vm.connect()
        assertNull(vm.state.value.openUrl)
        assertFalse(vm.state.value.busy)
        assertEquals(GarminNote.SignIn(GarminSignInResult.Connected), vm.state.value.note)
        assertEquals(IntegrationStatus.CONNECTED, vm.state.value.connection?.status)
    }

    @Test
    fun aSignInPageOpensInTheBrowser() = runTest {
        val vm = viewModel(FakeIntegrations(own.copy(status = IntegrationStatus.NOT_CONNECTED), "https://sign-in.test/?state=s"))
        vm.connect()
        assertEquals("https://sign-in.test/?state=s", vm.state.value.openUrl)
        assertNull(vm.state.value.note)
    }
}
