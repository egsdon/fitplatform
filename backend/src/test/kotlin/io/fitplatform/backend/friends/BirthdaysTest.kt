package io.fitplatform.backend.friends

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.friends.BirthdaySharingRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.SeasonEndDto
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.rank.Birthday
import io.fitplatform.contracts.rank.Season
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn
import kotlin.test.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class BirthdaysTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private fun friends(who: TokenResponse) = perform(get(ApiPaths.FRIENDS, who.accessToken)).decode<FriendsDto>()

    private fun join(a: TokenResponse, b: TokenResponse) {
        for ((x, y) in listOf(a to b, b to a)) {
            jdbc.sql("insert into friendship (user_id, friend_id, since) values (:x, :y, now())").param("x", UUID.fromString(x.userId)).param("y", UUID.fromString(y.userId)).update()
        }
    }

    private fun born(who: TokenResponse, day: LocalDate) {
        jdbc.sql("update user_profile set birth_date = :d, timezone = 'UTC' where user_id = :u").param("d", day.toJavaLocalDate()).param("u", UUID.fromString(who.userId)).update()
    }

    @Test
    fun `friends hear about a birthday only when told, and wish once`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        val stranger = register()
        join(ana, ben)
        assertNull(friends(ana).sharesBirthday)
        // The 28th of a February without a 29th is their day too.
        born(ana, Clock.System.todayIn(TimeZone.UTC).minus(DatePeriod(years = 28)))
        assertEquals(false, friends(ana).sharesBirthday)
        fun ofBen() = friends(ben).runners.single { !it.you }
        assertFalse(ofBen().birthday)
        perform(postAction(ApiPaths.friendsWish(ana.userId), ben.accessToken)).problem(404)

        assertEquals(true, perform(put(ApiPaths.FRIENDS_BIRTHDAY, BirthdaySharingRequest(true), ana.accessToken)).decode<FriendsDto>().sharesBirthday)
        assertTrue(ofBen().birthday && !ofBen().wished)
        repeat(2) { perform(postAction(ApiPaths.friendsWish(ana.userId), ben.accessToken)).decode<FriendsDto>() }
        assertTrue(ofBen().wished)
        assertEquals(listOf("Ben"), friends(ana).wishes)
        perform(postAction(ApiPaths.friendsWish(ana.userId), stranger.accessToken)).problem(404)
        perform(postAction(ApiPaths.friendsWish(ben.userId), ana.accessToken)).problem(404)

        perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(ben.userId), ana.accessToken))
        assertEquals(emptyList(), friends(ana).wishes, "nothing stays of whoever is blocked")
        perform(delete(ApiPaths.safetyBlock(ben.userId), ana.accessToken))
        join(ana, ben)

        born(ana, Clock.System.todayIn(TimeZone.UTC).minus(DatePeriod(years = 28, days = 40)))
        assertFalse(ofBen().birthday)
    }

    @Test
    fun `29 February is the 28th in other years`() {
        val born = LocalDate(2000, 2, 29)
        assertTrue(Birthday.on(born, LocalDate(2027, 2, 28)))
        assertFalse(Birthday.on(born, LocalDate(2028, 2, 28)))
        assertTrue(Birthday.on(born, LocalDate(2028, 2, 29)))
        assertFalse(Birthday.on(born, born))
    }

    @Test
    fun `the season that ended ranks friends by their best day of it`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        join(ana, ben)
        val over = Season.of(Season.of(Clock.System.todayIn(TimeZone.UTC)).start.minus(DatePeriod(days = 1)))
        val middle = over.start.toJavaLocalDate().plusDays(40).atTime(10, 0).toInstant(ZoneOffset.UTC)
        importFit(ana.accessToken, FitFixtures.activity(FitFixtures.Spec(start = middle, distanceM = 5200.0, speedMps = 10.0 / 3)))
        val end = perform(get(ApiPaths.FRIENDS_SEASON, ben.accessToken)).decode<SeasonEndDto>()
        assertEquals(over.start, end.start)
        // Ben didn't run then, so isn't in it.
        assertEquals(listOf("Ana"), end.runners.map { it.name })
        assertTrue(end.runners.single().points >= 26 && !end.runners.single().you)
    }
}
