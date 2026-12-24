package io.fitplatform.backend.friends

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.backend.testJpeg
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.Audience
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.contracts.api.friends.SeasonAward
import io.fitplatform.contracts.api.friends.SeasonEndDto
import io.fitplatform.contracts.api.friends.WonAwardsDto
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.rank.Season
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders

/** The invite and safety pages, others' pictures and a season's awards. */
class OpenPagesTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private fun invite(who: TokenResponse) = perform(postAction(ApiPaths.FRIENDS_INVITES, who.accessToken)).decode<InviteDto>().code
    private fun befriend(a: TokenResponse, b: TokenResponse) = perform(post(ApiPaths.FRIENDS, AddFriendRequest(invite(a)), b.accessToken)).decode<FriendsDto>()
    private fun page(path: String, language: String = "en") = perform(MockMvcRequestBuilders.get(path).header("Accept-Language", language)).response.also { it.characterEncoding = "UTF-8" }

    @Test
    fun `an invite's page names who sent it, in the reader's language, until it is used`() {
        val ana = register(displayName = "Ana <b>Berg")
        val code = invite(ana)
        val page = page(ApiPaths.invitePage(code))
        assertEquals(200, page.status)
        assertContains(page.contentAsString, "Ana invites you to run")
        assertContains(page.contentAsString, "fitplatform://invite/$code")
        assertFalse("Berg" in page.contentAsString, "the first name is enough")
        assertFalse(">$code<" in page.contentAsString, "nothing to type: the button carries it")
        assertContains(page.contentAsString, "open this link again")
        assertContains(page(ApiPaths.invitePage(code), "sq-AL,sq;q=0.9").contentAsString, "Ana të fton")
        assertEquals(1, perform(post(ApiPaths.FRIENDS, AddFriendRequest(code), register().accessToken)).decode<FriendsDto>().runners.count { it.you })
        assertEquals(404, page(ApiPaths.invitePage(code)).status)
        assertEquals(404, page(ApiPaths.invitePage("nothing")).status)
    }

    @Test
    fun `the safety page shows the place only once the phone is quiet, and that the run ended`() {
        val ana = register(displayName = "Ana Berg")
        perform(post(ApiPaths.SAFETY_RUN, SafetyRunRequest(Clock.System.now(), 10.0, 5), ana.accessToken)).problem(404)
        val token = perform(postAction(ApiPaths.SAFETY_LINK, ana.accessToken)).decode<SafetyLinkDto>().token!!
        val path = ApiPaths.watchPage(token)
        assertContains(page(path).contentAsString, "Ana isn't out running")
        val start = Clock.System.now() - 1.hours
        fun hear(run: SafetyRunRequest) = assertEquals(204, perform(post(ApiPaths.SAFETY_RUN, run, ana.accessToken)).response.status)
        hear(SafetyRunRequest(start, 4210.0, 1500, 52.5, 13.4))
        page(path).contentAsString.let {
            assertContains(it, "Ana is out running")
            assertContains(it, "4.2 km")
            assertFalse("52.5" in it, "not where")
        }
        val user = UUID.fromString(ana.userId)
        jdbc.sql("update safety_link set heard_at = now() - interval '20 minutes' where user_id = :u").param("u", user).update()
        page(path).contentAsString.let {
            assertContains(it, "No word from Ana")
            assertContains(it, "mlat=52.5")
        }
        hear(SafetyRunRequest(start, 5000.0, 1900, doneAt = Clock.System.now()))
        assertContains(page(path).contentAsString, "Ana has finished")
        // A late word of the same run, or of one before, doesn't put them out again.
        hear(SafetyRunRequest(start, 4900.0, 1800, 52.5, 13.4))
        hear(SafetyRunRequest(start - 60.minutes, 100.0, 60, 52.5, 13.4))
        assertContains(page(path).contentAsString, "Ana has finished")
        assertEquals(0, jdbc.sql("select count(*) from safety_link where user_id = :u and lat is not null").param("u", user).query(Int::class.java).single())

        val next = perform(postAction(ApiPaths.SAFETY_LINK, ana.accessToken)).decode<SafetyLinkDto>().token!!
        assertNotEquals(token, next)
        assertEquals(404, page(path).status)
        assertEquals(next, perform(get(ApiPaths.SAFETY_LINK, ana.accessToken)).decode<SafetyLinkDto>().token)
        assertNull(perform(delete(ApiPaths.SAFETY_LINK, ana.accessToken)).decode<SafetyLinkDto>().token)
        assertEquals(404, page(ApiPaths.watchPage(next)).status)
        perform(post(ApiPaths.SAFETY_RUN, SafetyRunRequest(start, -1.0, 5), ana.accessToken)).problem(400)
    }

    @Test
    fun `others see a picture unless it is kept back or they are blocked`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        val token = ana.accessToken
        fun person() = perform(get(ApiPaths.person(ana.userId), ben.accessToken)).decode<PersonDto>().person
        fun picture() = perform(get(ApiPaths.personPhoto(ana.userId), ben.accessToken)).response
        assertNull(person().photo)
        assertEquals(404, picture().status)
        val jpeg = testJpeg()
        assertEquals(204, perform(MockMvcRequestBuilders.multipart(ApiPaths.ME_PHOTO).file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "photo.jpg", "image/jpeg", jpeg)).header("Authorization", "Bearer $token")).response.status)
        assertNotNull(person().photo)
        assertTrue(picture().contentAsByteArray.contentEquals(jpeg))
        assertEquals(person().photo, befriend(ana, ben).runners.first { it.id == ana.userId }.photo)

        perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, true, photo = false), token))
        assertNull(person().photo)
        assertEquals(404, picture().status)
        // An app that doesn't know the choice leaves it.
        assertEquals(false, perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, true), token)).decode<PrivacyDto>().photo)
        perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, true, photo = true), token))
        assertEquals(200, picture().status)
        perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(ben.userId), token))
        assertEquals(404, picture().status)
    }

    @Test
    fun `a season's awards go to the best among friends and stay won`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        val over = Season.of(Season.of(Clock.System.todayIn(TimeZone.UTC)).start.minus(DatePeriod(days = 1)))
        fun run(who: TokenResponse, day: Long, hour: Int, m: Double) =
            importFit(who.accessToken, FitFixtures.activity(FitFixtures.Spec(start = over.start.toJavaLocalDate().plusDays(day).atTime(hour, 0).toInstant(ZoneOffset.UTC), distanceM = m, speedMps = 10.0 / 3)))
        run(ana, 40, 10, 5200.0)
        assertEquals(emptyList(), perform(get(ApiPaths.FRIENDS_SEASON, ana.accessToken)).decode<SeasonEndDto>().awards, "nobody to win against")
        befriend(ana, ben)
        run(ben, 41, 10, 3000.0)
        run(ben, 43, 11, 3100.0)
        val won = perform(get(ApiPaths.FRIENDS_SEASON, ben.accessToken)).decode<SeasonEndDto>().awards.associate { it.award to it.name }
        assertEquals("Ben", won[SeasonAward.DISTANCE])
        assertEquals("Ben", won[SeasonAward.RUNS])
        assertEquals("Ana", won[SeasonAward.LONGEST])
        assertTrue(SeasonAward.CHAMPION in won)
        perform(delete(ApiPaths.friend(ana.userId), ben.accessToken))
        val kept = perform(get(ApiPaths.FRIENDS_AWARDS, ben.accessToken)).decode<WonAwardsDto>().awards
        assertTrue(kept.all { it.season == over.start })
        assertEquals(2.0, kept.single { it.award == SeasonAward.RUNS }.value)
        assertTrue(kept.none { it.award == SeasonAward.LONGEST })
    }
}
