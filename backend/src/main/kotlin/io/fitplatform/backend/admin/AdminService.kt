package io.fitplatform.backend.admin

import io.fitplatform.backend.account.AccountService
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.identity.Admins
import io.fitplatform.backend.identity.AuthService
import io.fitplatform.backend.identity.ShutOut
import io.fitplatform.backend.identity.SignUpRule
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** What admins see and do. Whether someone is one was already asked: see `SecurityConfig`. */
@Service
class AdminService(
    private val jdbc: JdbcClient,
    private val admins: Admins,
    private val shutOut: ShutOut,
    private val auth: AuthService,
    private val accounts: AccountService,
    private val signUp: SignUpRule,
    private val plus: PlusService,
    private val switches: Switches,
    private val clock: Clock,
) {
    private data class Account(val id: UUID, val email: String, val name: String)

    private fun now() = clock.instant().toKotlinInstant()

    fun overview(): AdminOverviewDto = jdbc.sql(
        """
        select (select count(*) from user_account) as accounts,
               (select count(*) from user_account where created_at > :week) as fresh,
               (select count(distinct user_id) from activity where created_at > :week and deleted_at is null) as active,
               (select count(*) from activity where deleted_at is null) as activities,
               (select count(*) from user_account where status = 'DISABLED') as shut_out,
               (select count(*) from report where done_at is null) as reports
        """,
    ).param("week", (now() - 7.days).toOffsetDateTime()).query { rs, _ ->
        AdminOverviewDto(
            rs.getInt("accounts"), rs.getInt("fresh"), rs.getInt("active"), rs.getInt("activities"), rs.getInt("shut_out"), rs.getInt("reports"),
            switches = listOf(
                AdminSwitchDto(Switch.OPEN_SIGN_UP, signUp.open, works = signUp.canChange),
                AdminSwitchDto(Switch.PLUS_REQUIRED, plus.required),
            ),
            log = log(),
        )
    }.single()

    private fun log(): List<AdminLogDto> = jdbc.sql("select at, admin, action, about from admin_log order by n desc limit 50")
        .query { rs, _ -> AdminLogDto(rs.instant("at"), rs.getString("admin"), rs.getString("action"), rs.getString("about")) }.list()

    /** By a part of the name or the email; the newest first. */
    fun people(search: String): List<AdminPersonDto> = jdbc.sql(
        """
        select u.id, p.display_name, u.email, u.created_at, u.status, u.role, u.plus_gift_until,
               (select max(r.created_at) from refresh_token r where r.user_id = u.id) as seen,
               (select count(*) from activity a where a.user_id = u.id and a.deleted_at is null) as activities
        from user_account u join user_profile p on p.user_id = u.id
        where strpos(lower(u.email), :q) > 0 or strpos(lower(p.display_name), :q) > 0
        order by u.created_at desc limit :most
        """,
    ).param("q", search.trim().lowercase()).param("most", MOST).query { rs, _ ->
        val owner = admins.lists(rs.getString("email"))
        AdminPersonDto(
            rs.uuid("id").toString(), rs.getString("display_name"), rs.getString("email"), rs.instant("created_at"), rs.instantOrNull("seen"), rs.getInt("activities"),
            shutOut = rs.getString("status") != "ACTIVE", admin = owner || rs.getString("role") == "ADMIN", owner = owner,
            plusGiftUntil = rs.instantOrNull("plus_gift_until")?.takeIf { it > now() },
        )
    }.list()

    @Transactional
    fun change(admin: UUID, person: UUID, request: AdminPersonRequest) {
        val by = account(admin)
        val who = account(person)
        if (admins.lists(who.email) || person == admin) throw refused("The owner and your own account can't be changed here")
        // Admins can't turn on each other: that is the owner's.
        val rank = request.action == PersonAction.MAKE_ADMIN || request.action == PersonAction.TAKE_ADMIN
        if ((rank || admins.has(person)) && !admins.lists(by.email)) throw refused("Only the owner can change admins")
        when (request.action) {
            PersonAction.SHUT_OUT -> close(person)
            PersonAction.LET_IN -> {
                jdbc.sql("update user_account set status = 'ACTIVE' where id = :u").param("u", person).update()
                shutOut.set(person, false)
            }
            PersonAction.SIGN_OUT -> auth.signOutEverywhere(person)
            PersonAction.GIVE_PLUS -> jdbc.sql("update user_account set plus_gift_until = :t where id = :u").param("t", (now() + 365.days).toOffsetDateTime()).param("u", person).update()
            PersonAction.TAKE_PLUS -> jdbc.sql("update user_account set plus_gift_until = null where id = :u").param("u", person).update()
            PersonAction.CLEAR_NAME -> clearName(person)
            PersonAction.MAKE_ADMIN -> role(person, "ADMIN")
            PersonAction.TAKE_ADMIN -> role(person, "USER")
            PersonAction.DELETE -> {
                if (request.confirm?.trim()?.lowercase() != who.email) throw ApiException.validation(listOf(FieldError("confirm", "MISMATCH", "Type their email address")))
                accounts.remove(person)
                shutOut.set(person, true) // an access token still out there counts for nothing
            }
        }
        // A deleted account leaves no email behind.
        note(by, request.action.name, if (request.action == PersonAction.DELETE) null else who.email)
    }

    fun reports(): List<AdminReportDto> = jdbc.sql(
        """
        select r.id, r.at, r.reason, r.reported_id, u.email, r.name, r.words, p.display_name as by
        from report r join user_account u on u.id = r.reported_id left join user_profile p on p.user_id = r.reporter_id
        where r.done_at is null order by r.at limit :most
        """,
    ).param("most", MOST).query { rs, _ ->
        AdminReportDto(
            rs.uuid("id").toString(), rs.instant("at"), rs.getString("reason"), rs.uuid("reported_id").toString(), rs.getString("email"),
            rs.getString("name"), rs.getString("words"), rs.getString("by"),
        )
    }.list()

    @Transactional
    fun settle(admin: UUID, report: UUID, action: ReportAction) {
        val by = account(admin)
        val (person, comment) = jdbc.sql("select reported_id, comment_id from report where id = :r and done_at is null for update").param("r", report)
            .query { rs, _ -> rs.uuid("reported_id") to rs.getObject("comment_id") as UUID? }.optional().orElseThrow { missing("Report") }
        val who = account(person)
        if (action == ReportAction.REMOVE_AND_SHUT_OUT) {
            if (person == admin || admins.has(person)) throw refused("An admin's account can't be closed from a report")
            close(person)
        }
        if (action != ReportAction.KEEP) {
            if (comment != null) jdbc.sql("delete from run_comment where id = :c").param("c", comment).update() else clearName(person)
        }
        // The others about the same words, or the same person's name, are settled with it.
        jdbc.sql(
            """
            update report set done_at = :now, done_by = :a, outcome = :o
            where done_at is null and reported_id = :p and comment_id is not distinct from cast(:c as uuid)
            """,
        ).param("now", now().toOffsetDateTime()).param("a", admin).param("o", action.name).param("p", person).param("c", comment?.toString()).update()
        note(by, "REPORT_${action.name}", who.email)
    }

    @Transactional
    fun turn(admin: UUID, request: AdminSwitchRequest) {
        if (request.name == Switch.OPEN_SIGN_UP && !signUp.canChange) throw refused("Sign-up can't be opened without a mail account")
        switches.turn(request.name, request.on)
        note(account(admin), if (request.on) "TURNED_ON" else "TURNED_OFF", request.name.name)
    }

    private fun close(person: UUID) {
        jdbc.sql("update user_account set status = 'DISABLED' where id = :u").param("u", person).update()
        auth.signOutEverywhere(person)
        shutOut.set(person, true)
    }

    private fun clearName(person: UUID) {
        jdbc.sql("update user_profile set display_name = 'Runner', version = version + 1, updated_at = :now where user_id = :u")
            .param("now", now().toOffsetDateTime()).param("u", person).update()
    }

    private fun role(person: UUID, role: String) {
        jdbc.sql("update user_account set role = :r where id = :u").param("r", role).param("u", person).update()
    }

    private fun note(by: Account, action: String, about: String?) {
        jdbc.sql("insert into admin_log (at, admin, action, about) values (:now, :a, :x, :b)")
            .param("now", now().toOffsetDateTime()).param("a", by.email).param("x", action).param("b", about, java.sql.Types.VARCHAR).update()
    }

    private fun account(id: UUID): Account = jdbc.sql("select u.email, p.display_name from user_account u join user_profile p on p.user_id = u.id where u.id = :u").param("u", id)
        .query { rs, _ -> Account(id, rs.getString("email"), rs.getString("display_name")) }.optional().orElseThrow { missing("Account") }

    private fun missing(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")
    private fun refused(why: String) = ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, why)

    private companion object {
        const val MOST = 100
    }
}

@RestController
class AdminController(private val admin: AdminService) {
    @GetMapping(AdminPaths.OVERVIEW)
    fun overview(): AdminOverviewDto = admin.overview()

    @GetMapping(AdminPaths.PEOPLE)
    fun people(@RequestParam(defaultValue = "") q: String): List<AdminPersonDto> = admin.people(q)

    @PostMapping(AdminPaths.PERSON)
    fun change(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: AdminPersonRequest): AdminOverviewDto {
        admin.change(jwt.userId(), id, request)
        return admin.overview()
    }

    @GetMapping(AdminPaths.REPORTS)
    fun reports(): List<AdminReportDto> = admin.reports()

    @PostMapping(AdminPaths.REPORT)
    fun settle(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: AdminReportRequest): List<AdminReportDto> {
        admin.settle(jwt.userId(), id, request.action)
        return admin.reports()
    }

    @PutMapping(AdminPaths.SWITCHES)
    fun turn(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: AdminSwitchRequest): AdminOverviewDto {
        admin.turn(jwt.userId(), request)
        return admin.overview()
    }
}
