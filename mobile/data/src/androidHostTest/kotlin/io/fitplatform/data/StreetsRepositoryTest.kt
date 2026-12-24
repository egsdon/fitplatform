package io.fitplatform.data

import com.russhwolf.settings.MapSettings
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.repository.StreetsRepositoryImpl
import io.fitplatform.domain.Outcome
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class StreetsRepositoryTest {
    private var town = TownStreetsDto(StreetsStatus.READY, "Town", totalM = 900, ranM = 300, ran = listOf("a"), left = listOf("b", "c"))
    private val asked = mutableListOf<HttpRequestData>()
    private val api = FitApi(
        MockEngine { req ->
            asked += req
            val body = when (req.url.encodedPath) {
                ApiPaths.STREET -> ContractsJson.encodeToString(StreetDto.serializer(), StreetDto(req.url.parameters["name"].orEmpty(), listOf("x"), 120))
                ApiPaths.runStreets("r1") -> ContractsJson.encodeToString(RunStreetsDto.serializer(), RunStreetsDto(saved = listOf("Mill Street")))
                ApiPaths.STREET_ROUTES -> ContractsJson.encodeToString(StreetRoutesDto.serializer(), StreetRoutesDto())
                else -> ContractsJson.encodeToString(TownStreetsDto.serializer(), if (req.url.parameters["left"] == "false") town.copy(left = emptyList()) else town)
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        },
        ApiConfig("http://test.local/"), session,
    )
    private val session get() = SessionManager(MemoryTokenStore(StoredTokens("u1", "access", "refresh")))
    private var now = Instant.parse("2026-12-24T08:00:00Z")
    private val repo = StreetsRepositoryImpl(api, MapSettings(), session, Dispatchers.Unconfined, object : Clock { override fun now() = now })

    @Test
    fun aLoopPastLooseStreetsIsAskedForByName() = runTest {
        repo.routes(5000, loose = true)
        repo.routes(8000)
        assertEquals(listOf("5000" to "true", "8000" to null), asked.map { it.url.parameters["meters"] to it.url.parameters["loose"] })
    }

    @Test
    fun aStreetIsAskedForByItsWholeName() = runTest {
        for (name in listOf("Rruga A/B", "\"Old\" & new?", "Кнез улица")) assertEquals(name, (repo.street(name) as Outcome.Success).value.name)
    }

    @Test
    fun whatARunDidForTheStreetsIsAskedForByTheRun() = runTest {
        assertEquals(listOf("Mill Street"), (repo.ofRun("r1") as Outcome.Success).value.saved)
    }

    @Test
    fun itIsKnownWhenTheStreetsWereSaved() = runTest {
        assertEquals(null, repo.savedAt())
        repo.refresh()
        val then = now
        now += 30.hours
        assertEquals(then, repo.savedAt())
        repo.refresh(left = false)
        assertEquals(now, repo.savedAt())
    }

    @Test
    fun theStreetsNotRunStayAsSavedWhenTheyAreNotAskedFor() = runTest {
        repo.refresh()
        town = town.copy(ranM = 400, ran = listOf("a", "b"), left = listOf("c"))
        repo.refresh(left = false)
        assertEquals(town.copy(left = listOf("b", "c")), repo.observe().first())
        town = TownStreetsDto(StreetsStatus.READY, "Elsewhere", left = listOf("z"))
        repo.refresh(left = false)
        assertEquals(emptyList(), repo.observe().first()!!.left, "another town's are none of this one's")
    }
}
