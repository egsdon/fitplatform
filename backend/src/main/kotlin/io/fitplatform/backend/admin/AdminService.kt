package io.fitplatform.backend.admin

import io.fitplatform.backend.account.AccountService
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.friends.LiveRuns
import io.fitplatform.backend.identity.Admins
import io.fitplatform.backend.identity.AuthService
import io.fitplatform.backend.identity.ShutOut
import io.fitplatform.backend.identity.SignUpRule
import io.fitplatform.backend.news.Announcements
import io.fitplatform.backend.news.Online
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import java.sql.ResultSet
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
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
    private val online: Online,
    private val announcements: Announcements,
    private val clock: Clock,
) {
    private data class Account(val id: UUID, val email: String, val name: String)

    private fun now() = clock.instant().toKotlinInstant()

    fun overview(): AdminOverviewDto = jdbc.sql(
        """
        select (select count(*) from user_account) as accounts,
               (select count(*) from user_account where created_at > :week) as fresh,
               (select count(distinct user_id) from refresh_token where created_at > :week) as active,
               (select count(distinct user_id) from refresh_token where created_at >= :day) as today,
               (select count(*) from activity where deleted_at is null) as activities,
               (select count(*) from user_account where status = 'DISABLED') as shut_out,
               (select count(*) from report where done_at is null) as reports,
               (select count(*) from live_run where updated_at > :lately) as out_now,
               (select count(*) from plus where until > :now) as paid,
               (select count(*) from user_account where plus_gift_until > :now) as given
        """,
    ).param("week", (now() - 7.days).toOffsetDateTime()).param("day", now().toOffsetDateTime().truncatedTo(ChronoUnit.DAYS))
        .param("lately", (now() - LiveRuns.QUIET).toOffsetDateTime()).param("now", now().toOffsetDateTime()).query { rs, _ ->
        AdminOverviewDto(
            rs.getInt("accounts"), rs.getInt("fresh"), rs.getInt("active"), rs.getInt("activities"), rs.getInt("shut_out"), rs.getInt("reports"),
            rs.getInt("today"), rs.getInt("out_now"), rs.getInt("paid"), rs.getInt("given"),
            switches = listOf(
                AdminSwitchDto(Switch.OPEN_SIGN_UP, signUp.open, works = signUp.canChange),
                AdminSwitchDto(Switch.ALL_INVITE, signUp.open || switches.of(Switch.ALL_INVITE) == true, works = !signUp.open),
                AdminSwitchDto(Switch.COMMENTS, switches.of(Switch.COMMENTS) != false),
                AdminSwitchDto(Switch.PLUS_REQUIRED, plus.required),
            ),
            message = announcements.current()?.let { AdminMessageDto(it.text, it.until) },
            log = log(),
        )
    }.single()

    fun online(): AdminOnlineDto = AdminOnlineDto(
        jdbc.sql("select user_id, display_name from user_profile where user_id in (:ids) order by lower(display_name), user_id").param("ids", online.ids() + NOBODY)
            .query { rs, _ -> AdminNameDto(rs.uuid("user_id").toString(), rs.getString("display_name")) }.list(),
        jdbc.sql("select count(*) from live_run where updated_at > :lately").param("lately", (now() - LiveRuns.QUIET).toOffsetDateTime()).query(Int::class.java).single(),
    )

    @Transactional
    fun tell(admin: UUID, request: AdminMessageRequest) {
        val text = request.text.trim()
        if (text.isEmpty() || text.length > AdminMessageRequest.MOST) throw ApiException.validation(listOf(FieldError("text", "LENGTH", "1 to ${AdminMessageRequest.MOST} characters")))
        if (request.days !in 1..30) throw ApiException.validation(listOf(FieldError("days", "RANGE", "1 to 30 days")))
        announcements.show(text, request.days)
        note(account(admin), "MESSAGE", text)
    }

    @Transactional
    fun untell(admin: UUID) {
        if (announcements.end()) note(account(admin), "MESSAGE_END", null)
    }

    /** The newest first, 50 at a time: those older than [before]; only about [about] when it is given. */
    fun log(before: Long? = null, about: String? = null): List<AdminLogDto> = jdbc.sql(
        """
        select n, at, admin, action, about from admin_log
        where n < :before and (cast(:about as text) is null or about = :about) order by n desc limit $PAGE
        """,
    ).param("before", before ?: Long.MAX_VALUE).param("about", about, java.sql.Types.VARCHAR)
        .query { rs, _ -> AdminLogDto(rs.getLong("n"), rs.instant("at"), rs.getString("admin"), rs.getString("action"), rs.getString("about")) }.list()

    /** By a part of the name or the email, a page at a time. */
    fun people(search: String, shown: PeopleShown, sort: PeopleSort, from: Int): AdminPeopleDto {
        val which = when (shown) {
            PeopleShown.ALL -> "true"
            PeopleShown.ACTIVE -> "seen > :week"
            PeopleShown.QUIET -> "(seen is null or seen < :month)"
            PeopleShown.PLUS -> "(plus_gift_until > :now or paid > :now)"
            PeopleShown.ONLINE -> "id in (:online)"
            PeopleShown.ADMINS -> "(role = 'ADMIN' or email in (:owners))"
            PeopleShown.CLOSED -> "status <> 'ACTIVE'"
        }
        val order = when (sort) {
            PeopleSort.NEWEST -> "created_at desc"
            PeopleSort.LAST_SEEN -> "seen desc nulls last"
            PeopleSort.ACTIVITIES -> "activities desc"
            PeopleSort.NAME -> "lower(display_name)"
        }
        fun ask(what: String) = jdbc.sql("select $what").param("q", search.trim().lowercase()).param("week", (now() - 7.days).toOffsetDateTime())
            .param("month", (now() - 30.days).toOffsetDateTime()).param("now", now().toOffsetDateTime()).param("owners", admins.owners + "").param("online", online.ids() + NOBODY)
        val where = "from ($PEOPLE) x where (strpos(lower(email), :q) > 0 or strpos(lower(display_name), :q) > 0) and $which"
        return AdminPeopleDto(
            ask("count(*) $where").query(Int::class.java).single(),
            ask("* $where order by $order, id limit $PAGE offset :from").param("from", from.coerceAtLeast(0)).query(::person).list(),
        )
    }

    /** Everyone, to keep as a file. */
    @Transactional
    fun export(admin: UUID): List<AdminPersonDto> {
        note(account(admin), "EXPORTED", null)
        return jdbc.sql("$PEOPLE order by u.created_at").query(::person).list()
    }

    private fun person(rs: ResultSet, @Suppress("UNUSED_PARAMETER") row: Int): AdminPersonDto {
        val owner = admins.lists(rs.getString("email"))
        val here = online.ids()
        return AdminPersonDto(
            rs.uuid("id").toString(), rs.getString("display_name"), rs.getString("email"), rs.instant("created_at"), rs.instantOrNull("seen"), rs.getInt("activities"),
            shutOut = rs.getString("status") != "ACTIVE", admin = owner || rs.getString("role") == "ADMIN", owner = owner,
            plusGiftUntil = rs.instantOrNull("plus_gift_until")?.takeIf { it > now() },
            plusPaidUntil = rs.instantOrNull("paid")?.takeIf { it > now() },
            online = rs.uuid("id") in here,
        )
    }

    fun page(id: UUID): AdminPersonPageDto {
        val person = jdbc.sql("$PEOPLE where u.id = :u").param("u", id).query(::person).optional().orElseThrow { missing("Account") }
        fun names(sql: String) = jdbc.sql(sql).param("u", id).query { rs, _ -> AdminNameDto(rs.uuid("user_id").toString(), rs.getString("display_name")) }.list()
        val friends = names("select p.user_id, p.display_name from friendship f join user_profile p on p.user_id = f.friend_id where f.user_id = :u order by f.since")
        val invitedBy = names("select p.user_id, p.display_name from invite i join user_profile p on p.user_id = i.user_id where i.used_by = :u order by i.used_at limit 1").firstOrNull()
        return jdbc.sql(
            """
            select (select terms_at from user_account where id = :u) as agreed,
                   (select count(*) from activity where user_id = :u and deleted_at is null and start_at > :month) as lately,
                   (select count(*) from activity where user_id = :u and deleted_at is null and ${AdminNumbers.RECORDED}) as recorded,
                   (select max(start_at) from activity where user_id = :u and deleted_at is null) as last_activity,
                   exists (select 1 from training_plan where user_id = :u and status in ('ACTIVE', 'PAUSED')) as plan,
                   (select c.name from crew_member m join crew c on c.id = m.crew_id where m.user_id = :u) as crew,
                   (select count(*) from invite where user_id = :u and used_by is not null) as invited,
                   (select count(*) from run_comment where user_id = :u) as comments,
                   exists (select 1 from external_integration where user_id = :u and status = 'CONNECTED') as garmin,
                   exists (select 1 from intervals_connection where user_id = :u and status = 'CONNECTED') as intervals,
                   (select string_agg(platform, ',' order by registered_at) from push_device where user_id = :u) as phones,
                   (select count(distinct family_id) from refresh_token where user_id = :u and revoked_at is null and expires_at > :now) as sign_ins,
                   (select count(*) from user_block where blocked_id = :u) as blocked_by
            """,
        ).param("u", id).param("month", (now() - 30.days).toOffsetDateTime()).param("now", now().toOffsetDateTime()).query { rs, _ ->
            AdminPersonPageDto(
                person, rs.instantOrNull("agreed"), rs.getInt("lately"), rs.getInt("recorded"), rs.instantOrNull("last_activity"), rs.getBoolean("plan"),
                friends, rs.getString("crew"), invitedBy, rs.getInt("invited"), rs.getInt("comments"), rs.getBoolean("garmin"), rs.getBoolean("intervals"),
                rs.getString("phones")?.split(',').orEmpty(), rs.getInt("sign_ins"), rs.getInt("blocked_by"),
                reports = reports("r.reported_id = :p", id), log = log(about = person.email),
            )
        }.single()
    }

    fun crews(): List<AdminCrewDto> = jdbc.sql(
        """
        select c.id, c.name, c.created_at, m.user_id, p.display_name
        from crew c left join crew_member m on m.crew_id = c.id left join user_profile p on p.user_id = m.user_id
        order by c.created_at desc, c.id, m.joined_at
        """,
    ).query { rs, _ ->
        AdminCrewDto(rs.uuid("id").toString(), rs.getString("name"), rs.instant("created_at"), emptyList()) to
            rs.getString("display_name")?.let { AdminNameDto(rs.uuid("user_id").toString(), it) }
    }.list().groupBy({ it.first }, { it.second }).map { (crew, members) -> crew.copy(members = members.filterNotNull()) }

    @Transactional
    fun changeCrew(admin: UUID, crew: UUID, action: CrewAction) {
        val name = jdbc.sql("select name from crew where id = :c").param("c", crew).query(String::class.java).optional().orElseThrow { missing("Crew") }
        when (action) {
            CrewAction.CLEAR_NAME -> jdbc.sql("update crew set name = 'Crew' where id = :c").param("c", crew).update()
            CrewAction.CLOSE -> jdbc.sql("delete from crew where id = :c").param("c", crew).update()
        }
        note(account(admin), "CREW_${action.name}", name)
    }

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
            PersonAction.GIVE_PLUS -> if (request.days !in 1..MOST_GIVEN) throw ApiException.validation(listOf(FieldError("days", "RANGE", "1 to $MOST_GIVEN days"))) else jdbc.sql("update user_account set plus_gift_until = :t where id = :u").param("t", (now() + request.days.days).toOffsetDateTime()).param("u", person).update()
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

    /** Open ones, the oldest first; or [settled] ones, the newest first. */
    fun reports(settled: Boolean): List<AdminReportDto> = reports(if (settled) "r.done_at is not null" else "r.done_at is null")

    private fun reports(which: String, person: UUID? = null): List<AdminReportDto> = jdbc.sql(
        """
        select r.id, r.at, r.reason, r.reported_id, u.email, r.name, r.words, p.display_name as by, r.outcome, r.done_at, d.display_name as done_by
        from report r join user_account u on u.id = r.reported_id
        left join user_profile p on p.user_id = r.reporter_id left join user_profile d on d.user_id = r.done_by
        where $which order by r.done_at desc nulls first, r.at limit $MOST
        """,
    ).param("p", person, java.sql.Types.OTHER).query { rs, _ ->
        AdminReportDto(
            rs.uuid("id").toString(), rs.instant("at"), rs.getString("reason"), rs.uuid("reported_id").toString(), rs.getString("email"),
            rs.getString("name"), rs.getString("words"), rs.getString("by"), rs.getString("outcome"), rs.instantOrNull("done_at"), rs.getString("done_by"),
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
        const val PAGE = 50
        const val MOST_GIVEN = 3650

        /** So that a list of ids is never empty. */
        val NOBODY = UUID(0, 0)

        const val PEOPLE = """
            select u.id, p.display_name, u.email, u.created_at, u.status, u.role, u.plus_gift_until,
                   (select s.until from plus s where s.user_id = u.id) as paid,
                   (select max(r.created_at) from refresh_token r where r.user_id = u.id) as seen,
                   (select count(*) from activity a where a.user_id = u.id and a.deleted_at is null) as activities
            from user_account u join user_profile p on p.user_id = u.id
        """
    }
}

@RestController
class AdminController(private val admin: AdminService, private val numbers: AdminNumbers, private val crashes: Crashes) {
    @GetMapping(AdminPaths.OVERVIEW)
    fun overview(): AdminOverviewDto = admin.overview()

    @GetMapping(AdminPaths.PEOPLE)
    fun people(
        @RequestParam(defaultValue = "") q: String,
        @RequestParam(defaultValue = "ALL") show: PeopleShown,
        @RequestParam(defaultValue = "NEWEST") sort: PeopleSort,
        @RequestParam(defaultValue = "0") from: Int,
    ): AdminPeopleDto = admin.people(q, show, sort, from)

    @GetMapping(AdminPaths.PERSON)
    fun person(@PathVariable id: UUID): AdminPersonPageDto = admin.page(id)

    /** Written down in the log, so not a plain look. */
    @PostMapping(AdminPaths.EXPORT)
    fun export(@AuthenticationPrincipal jwt: Jwt): List<AdminPersonDto> = admin.export(jwt.userId())

    @GetMapping(AdminPaths.NUMBERS)
    fun numbers(@RequestParam(defaultValue = "30") days: Int): AdminNumbersDto = numbers.numbers(days)

    @GetMapping(AdminPaths.SERVER)
    fun server(): AdminServerDto = numbers.server()

    @GetMapping(AdminPaths.CRASHES)
    fun crashes(): List<AdminCrashDto> = crashes.all()

    @GetMapping(AdminPaths.LOG)
    fun log(@RequestParam(required = false) before: Long?): List<AdminLogDto> = admin.log(before)

    @GetMapping(AdminPaths.CREWS)
    fun crews(): List<AdminCrewDto> = admin.crews()

    @PostMapping(AdminPaths.CREW)
    fun changeCrew(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: AdminCrewRequest): List<AdminCrewDto> {
        admin.changeCrew(jwt.userId(), id, request.action)
        return admin.crews()
    }

    @PostMapping(AdminPaths.PERSON)
    fun change(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: AdminPersonRequest): AdminOverviewDto {
        admin.change(jwt.userId(), id, request)
        return admin.overview()
    }

    @GetMapping(AdminPaths.REPORTS)
    fun reports(@RequestParam(defaultValue = "false") settled: Boolean): List<AdminReportDto> = admin.reports(settled)

    @PostMapping(AdminPaths.REPORT)
    fun settle(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: AdminReportRequest): List<AdminReportDto> {
        admin.settle(jwt.userId(), id, request.action)
        return admin.reports(settled = false)
    }

    @GetMapping(AdminPaths.ONLINE)
    fun online(): AdminOnlineDto = admin.online()

    @PutMapping(AdminPaths.MESSAGE)
    fun tell(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: AdminMessageRequest): AdminOverviewDto {
        admin.tell(jwt.userId(), request)
        return admin.overview()
    }

    @DeleteMapping(AdminPaths.MESSAGE)
    fun untell(@AuthenticationPrincipal jwt: Jwt): AdminOverviewDto {
        admin.untell(jwt.userId())
        return admin.overview()
    }

    @PutMapping(AdminPaths.SWITCHES)
    fun turn(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: AdminSwitchRequest): AdminOverviewDto {
        admin.turn(jwt.userId(), request)
        return admin.overview()
    }
}
