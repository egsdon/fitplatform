package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.fit.PHONE_MAKER
import io.fitplatform.contracts.fit.PHONE_PRODUCT
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.HealthRepository
import io.fitplatform.domain.HealthSettings
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.health.HealthBook
import io.fitplatform.shared.health.HealthStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class HealthBookTest {
    private var now = Instant.parse("2026-12-23T12:00:00Z")
    private var online = true
    private val sent = mutableListOf<HealthRequest>()
    private val from = mutableListOf<LocalDate>()
    private val saved = mutableListOf<String>()
    private var refuses = false
    private val settings = object : HealthSettings {
        override var since: Instant? = null
        override var lastRead: Instant? = null
        override var saved = emptySet<String>()
    }
    private val phone = DeviceDto(PHONE_MAKER, PHONE_PRODUCT)
    private val activities = FakeActivities(
        aRun("old", "2026-12-20T07:00:00Z").copy(device = phone),
        aRun("watch", "2026-12-23T13:00:00Z"),
        aRun("phone", "2026-12-23T13:00:00Z").copy(device = phone),
    )
    private val book = HealthBook(
        object : HealthStore {
            override val apple = false
            override val available = true
            override suspend fun days(from: LocalDate, to: LocalDate, zone: TimeZone): List<HealthDayDto> {
                this@HealthBookTest.from += from
                return listOf(HealthDayDto(to, sleepSeconds = 7 * 3600))
            }
            override suspend fun activities(since: Instant) = emptyList<HealthActivityDto>()
            override suspend fun save(run: ActivitySummary) {
                if (refuses) error("not allowed")
                saved += run.id
            }
        },
        object : HealthRepository {
            override suspend fun send(health: HealthRequest): Outcome<Int> = if (online) Outcome.Success(0).also { sent += health } else Outcome.Failure(AppError.Network)
            override suspend fun forget(): Outcome<Unit> = if (online) Outcome.Success(Unit) else Outcome.Failure(AppError.Network)
        },
        settings, activities, object : Clock { override fun now() = this@HealthBookTest.now }, { TimeZone.UTC },
    )

    @Test
    fun theFirstTimeGoesFarBackAndLaterOnlyALittle() = runTest {
        assertTrue(book.connect())
        assertTrue(book.on.value)
        now += 5.minutes
        book.look()
        assertEquals(1, sent.size)
        now += 5.minutes
        book.look()
        assertEquals(listOf(LocalDate(2026, 11, 25), LocalDate(2026, 12, 21)), from)
    }

    @Test
    fun onlyRunsRecordedHereSinceThenAreSavedAndEachOnce() = runTest {
        refuses = true
        book.connect()
        assertEquals(emptyList(), saved)
        refuses = false
        repeat(2) {
            now += 20.minutes
            book.look()
        }
        assertEquals(listOf("phone"), saved)
    }

    @Test
    fun withoutAConnectionItStaysAsItWas() = runTest {
        online = false
        assertFalse(book.connect())
        assertFalse(book.on.value)
        assertNull(settings.since)
        online = true
        book.connect()
        online = false
        assertFalse(book.disconnect())
        assertTrue(book.on.value)
        online = true
        assertTrue(book.disconnect())
        assertFalse(book.on.value)
    }
}
