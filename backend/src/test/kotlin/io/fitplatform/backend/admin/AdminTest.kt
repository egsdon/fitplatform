package io.fitplatform.backend.admin

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.ReportRequest
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

class AdminTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private val password = "correct horse battery"

    private fun owner(): TokenResponse {
        val res = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(OWNER, password)))
        return if (res.response.status == 200) res.decode() else register(OWNER)
    }

    private fun act(admin: TokenResponse, on: TokenResponse, action: PersonAction, confirm: String? = null) =
        perform(post("${AdminPaths.PEOPLE}/${on.userId}", AdminPersonRequest(action, confirm), admin.accessToken))

    private fun find(admin: TokenResponse, email: String) = perform(get(AdminPaths.PEOPLE, admin.accessToken).param("q", email)).decode<List<AdminPersonDto>>().singleOrNull()

    @Test
    fun `nobody else gets in, on any address of it`() {
        val someone = register()
        for (path in listOf(AdminPaths.OVERVIEW, AdminPaths.PEOPLE, AdminPaths.REPORTS, "${AdminPaths.BASE}/anything")) {
            perform(get(path)).problem(401)
            perform(get(path, someone.accessToken)).problem(403)
        }
        act(someone, someone, PersonAction.MAKE_ADMIN).problem(403)
        assertEquals(200, perform(get(AdminPaths.PAGE)).response.status, "the page itself says nothing")
    }

    @Test
    fun `a closed account is out at once, everywhere, until it is opened`() {
        val owner = owner()
        val email = uniqueEmail()
        val who = register(email)
        assertEquals(200, act(owner, who, PersonAction.SHUT_OUT).response.status)
        perform(get(ApiPaths.ME_PROFILE, who.accessToken)).problem(401)
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(who.refreshToken))).problem(401)
        perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).problem(401)
        assertTrue(find(owner, email)!!.shutOut)
        act(owner, who, PersonAction.LET_IN)
        assertEquals(200, perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).response.status)
    }

    @Test
    fun `the owner makes admins, who can't touch each other or the owner`() {
        val owner = owner()
        val a = register()
        val b = register()
        act(owner, a, PersonAction.MAKE_ADMIN)
        act(owner, b, PersonAction.MAKE_ADMIN)
        assertEquals(200, perform(get(AdminPaths.OVERVIEW, a.accessToken)).response.status)
        act(a, b, PersonAction.SHUT_OUT).problem(409)
        act(a, b, PersonAction.TAKE_ADMIN).problem(409)
        act(a, owner, PersonAction.DELETE, OWNER).problem(409)
        act(a, a, PersonAction.SIGN_OUT).problem(409)
        act(owner, a, PersonAction.TAKE_ADMIN)
        perform(get(AdminPaths.OVERVIEW, a.accessToken)).problem(403)
    }

    @Test
    fun `deleting needs their email, and leaves none in the log`() {
        val owner = owner()
        val email = uniqueEmail()
        val who = register(email)
        act(owner, who, PersonAction.DELETE, "wrong").problem(400)
        assertNotNull(find(owner, email))
        val overview = act(owner, who, PersonAction.DELETE, email).decode<AdminOverviewDto>()
        assertNull(find(owner, email))
        assertEquals("DELETE" to null, overview.log.first().let { it.action to it.about })
        perform(get(ApiPaths.ME_PROFILE, who.accessToken)).problem(401)
    }

    @Test
    fun `a report leads to the comment going, once for all who reported it`() {
        val owner = owner()
        val writer = register(displayName = "Loud")
        val run = importFit(writer.accessToken, io.fitplatform.backend.activity.FitFixtures.activity())
        val comment = UUID.randomUUID()
        jdbc.sql("insert into run_comment (id, activity_id, user_id, text, at) values (:c, :a, :u, 'not nice', now())")
            .param("c", comment).param("a", UUID.fromString(run)).param("u", UUID.fromString(writer.userId)).update()
        repeat(2) {
            val report = ReportRequest(writer.userId, comment.toString(), ReportReason.RUDE)
            assertEquals(204, perform(post(ApiPaths.SAFETY_REPORTS, report, register().accessToken)).response.status)
        }
        fun open() = perform(get(AdminPaths.REPORTS, owner.accessToken)).decode<List<AdminReportDto>>().filter { it.person == writer.userId }
        assertEquals(listOf("not nice", "not nice"), open().map { it.words })
        val id = open().first().id
        perform(post("${AdminPaths.REPORTS}/$id", AdminReportRequest(ReportAction.REMOVE), owner.accessToken))
        assertTrue(open().isEmpty())
        assertEquals(0, jdbc.sql("select count(*) from run_comment where id = :c").param("c", comment).query(Int::class.java).single())
        perform(post("${AdminPaths.REPORTS}/$id", AdminReportRequest(ReportAction.REMOVE), owner.accessToken)).problem(404)

        perform(post(ApiPaths.SAFETY_REPORTS, ReportRequest(writer.userId, reason = ReportReason.FAKE), register().accessToken))
        perform(post("${AdminPaths.REPORTS}/${open().single().id}", AdminReportRequest(ReportAction.REMOVE), owner.accessToken))
        assertEquals("Runner", perform(get(ApiPaths.ME_PROFILE, writer.accessToken)).decode<ProfileDto>().displayName)
    }

    @Test
    fun `Plus is asked for with a switch, and given as a present`() {
        val owner = owner()
        val who = register()
        fun plus() = perform(get(ApiPaths.ME_PLUS, who.accessToken)).decode<PlusDto>().active
        fun turn(on: Boolean) = perform(put(AdminPaths.SWITCHES, AdminSwitchRequest(Switch.PLUS_REQUIRED, on), owner.accessToken)).decode<AdminOverviewDto>()
        try {
            assertTrue(turn(true).switches.single { it.name == Switch.PLUS_REQUIRED }.on)
            assertFalse(plus())
            act(owner, who, PersonAction.GIVE_PLUS)
            assertTrue(plus())
            act(owner, who, PersonAction.TAKE_PLUS)
            assertFalse(plus())
        } finally {
            turn(false)
            jdbc.sql("delete from server_switch").update()
        }
        assertTrue(plus())
        // No mail account here, so emails couldn't be confirmed.
        perform(put(AdminPaths.SWITCHES, AdminSwitchRequest(Switch.OPEN_SIGN_UP, true), owner.accessToken)).problem(409)
    }

    companion object {
        private const val OWNER = "the-owner@example.com"

        @JvmStatic
        @DynamicPropertySource
        fun admins(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.security.admin-emails") { OWNER }
        }
    }
}
