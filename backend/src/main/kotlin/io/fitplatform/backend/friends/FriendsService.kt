package io.fitplatform.backend.friends

import io.fitplatform.backend.account.ProfilePhotos
import io.fitplatform.backend.admin.Switch
import io.fitplatform.backend.admin.Switches
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.identity.SignUpRule
import io.fitplatform.backend.rank.RunnerPoints
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.BattleAnswerRequest
import io.fitplatform.contracts.api.friends.BattleRequest
import io.fitplatform.contracts.api.friends.BetAnswerRequest
import io.fitplatform.contracts.api.friends.BetRequest
import io.fitplatform.contracts.api.friends.BirthdaySharingRequest
import io.fitplatform.contracts.api.friends.CheerRequest
import io.fitplatform.contracts.api.friends.CommentRequest
import io.fitplatform.contracts.api.friends.CrewRequest
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheerRequest
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.friends.NewCrewRequest
import io.fitplatform.contracts.api.friends.RelayRequest
import io.fitplatform.contracts.api.friends.ReplaysDto
import io.fitplatform.contracts.api.friends.RivalRequest
import io.fitplatform.contracts.api.friends.RunSharingRequest
import io.fitplatform.contracts.api.friends.SeasonEndDto
import io.fitplatform.contracts.api.friends.SeasonRunnerDto
import io.fitplatform.contracts.api.friends.WonAwardsDto
import io.fitplatform.contracts.rank.Season
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Repository
class FriendRepository(private val jdbc: JdbcClient) {
    /** Friends with their names. */
    fun of(userId: UUID): List<Pair<UUID, String>> = jdbc.sql(
        "select p.user_id, p.display_name from friendship f join user_profile p on p.user_id = f.friend_id where f.user_id = :u order by p.user_id",
    ).param("u", userId).query { rs, _ -> rs.uuid("user_id") to rs.getString("display_name") }.list()

    /** What names the pictures of those who show theirs. */
    fun photos(of: List<UUID>): Map<UUID, String> =
        jdbc.sql("select p.user_id, a.photo_key from user_profile p join user_account a on a.id = p.user_id where p.user_id in (:of) and p.photo_shown and a.photo_key is not null")
            .param("of", of).query { rs, _ -> rs.uuid("user_id") to ProfilePhotos.tag(rs.getString("photo_key")) }.list().toMap()

    fun name(userId: UUID): String =
        jdbc.sql("select display_name from user_profile where user_id = :u").param("u", userId).query(String::class.java).single()

    /** Friends at once: each follows the other. */
    /** [a] invited [b], to whom it is no news. */
    fun join(a: UUID, b: UUID, now: Instant) {
        jdbc.sql("insert into follow (user_id, followed_id, accepted, since, known) values (:a, :b, true, :now, true), (:b, :a, true, :now, false) on conflict (user_id, followed_id) do update set accepted = true")
            .param("a", a).param("b", b).param("now", now.toOffsetDateTime()).update()
        jdbc.sql("insert into friendship (user_id, friend_id, since) values (:a, :b, :now), (:b, :a, :now) on conflict do nothing")
            .param("a", a).param("b", b).param("now", now.toOffsetDateTime()).update()
    }

    /** Neither follows the other any more. */
    fun part(a: UUID, b: UUID): Boolean {
        jdbc.sql("delete from follow where (user_id = :a and followed_id = :b) or (user_id = :b and followed_id = :a)").param("a", a).param("b", b).update()
        return jdbc.sql("delete from friendship where (user_id = :a and friend_id = :b) or (user_id = :b and friend_id = :a)").param("a", a).param("b", b).update() > 0
    }

    /** Keeps the newest codes only: an older one nobody used stops working. */
    fun saveInvite(code: String, userId: UUID, now: Instant, expiresAt: Instant, keep: Int) {
        jdbc.sql("insert into invite (code, user_id, created_at, expires_at) values (:c, :u, :now, :ends)")
            .param("c", code).param("u", userId).param("now", now.toOffsetDateTime()).param("ends", expiresAt.toOffsetDateTime()).update()
        jdbc.sql(
            """
            delete from invite where user_id = :u and used_at is null and (expires_at <= :now or code not in
              (select code from invite where user_id = :u and used_at is null order by created_at desc, code limit :keep))
            """,
        ).param("u", userId).param("now", now.toOffsetDateTime()).param("keep", keep).update()
    }

    /** Whose code it is, while it can still be used. */
    fun inviter(code: String, now: Instant): UUID? =
        jdbc.sql("select user_id from invite where code = :c and used_at is null and expires_at > :now")
            .param("c", code).param("now", now.toOffsetDateTime()).query { rs, _ -> rs.uuid("user_id") }.optional().orElse(null)

    /** False when someone else was faster. */
    fun use(code: String, by: UUID, now: Instant): Boolean =
        jdbc.sql("update invite set used_by = :by, used_at = :now where code = :c and used_at is null and expires_at > :now")
            .param("c", code).param("by", by).param("now", now.toOffsetDateTime()).update() == 1
}

/** One-time codes between people: see V32__friends.sql. */
@Service
class Invites(private val repo: FriendRepository, private val blocks: Blocks, private val jdbc: JdbcClient, private val signUp: SignUpRule, private val switches: Switches, private val clock: Clock) {
    private val random = SecureRandom()

    /** Whether [userId]'s codes let someone new in: the owner's do, and everyone's on a server open to all or where an admin turned that on. */
    fun opensAccounts(userId: UUID): Boolean =
        signUp.open || switches.of(Switch.ALL_INVITE) == true || jdbc.sql("select email from user_account where id = :u").param("u", userId).query(String::class.java).optional().map(signUp::lets).orElse(false)

    @Transactional
    fun make(userId: UUID): InviteDto {
        val now = clock.instant().toKotlinInstant()
        val code = (1..LENGTH).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")
        repo.saveInvite(code, userId, now, now + LASTS, OPEN)
        return InviteDto(code.chunked(LENGTH / 2).joinToString("-"), now + LASTS, opensAccounts(userId))
    }

    /** The name of whoever made [code], while it still works. */
    fun from(code: String): String? = repo.inviter(plain(code), clock.instant().toKotlinInstant())?.let(repo::name)

    /** Whether [code] may open an account here. */
    fun letsIn(code: String): Boolean = repo.inviter(plain(code), clock.instant().toKotlinInstant())?.let(::opensAccounts) == true

    /** Uses [code] for [userId], who becomes the friend of whoever made it. [field] is where the form asked for it. */
    @Transactional
    fun use(code: String, userId: UUID, field: String) {
        val now = clock.instant().toKotlinInstant()
        val plain = plain(code)
        val from = repo.inviter(plain, now) ?: throw invalid(field)
        if (from == userId) throw ApiException.validation(listOf(FieldError(field, "OWN_CODE", "This is your own code: send it to a friend")))
        if (from in blocks.hidden(userId) || !repo.use(plain, userId, now)) throw invalid(field)
        repo.join(from, userId, now)
    }

    fun invalid(field: String): ApiException =
        ApiException.validation(listOf(FieldError(field, "INVITE_INVALID", "This code doesn't work, or was used already")))

    private fun plain(code: String) = code.uppercase().filter { it.isLetterOrDigit() }

    companion object {
        /** Without those that look alike: 0 and O, 1, I and L. */
        private const val LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        private const val LENGTH = 8

        /** How many unused codes someone can have out at a time. */
        const val OPEN = 20
        val LASTS = 14.days
    }
}

@Service
class FriendsService(
    private val repo: FriendRepository,
    private val invites: Invites,
    private val points: RunnerPoints,
    private val rivals: Rivals,
    private val runs: FriendRuns,
    private val crews: Crews,
    private val battles: Battles,
    private val live: LiveRuns,
    private val relays: Relays,
    private val bets: Bets,
    private val birthdays: Birthdays,
    private val awards: SeasonAwards,
    private val clock: Clock,
) {
    fun of(userId: UUID): FriendsDto {
        val birthday = birthdays.of(userId)
        val all = listOf(userId to repo.name(userId)) + repo.of(userId)
        val crew = crews.of(userId)
        val photos = repo.photos(all.map { it.first })
        val days = runs.days(userId, all.map { it.first })
        return FriendsDto(
            all.map { (id, name) ->
                val p = points.of(id)
                FriendDto(id.toString(), name, p.month, p.week, you = id == userId, badge = bets.badge(id), birthday = id in birthday, wished = birthday[id] == true, photo = photos[id], days = days[id])
            }.sortedWith(compareByDescending<FriendDto> { it.weekPoints }.thenByDescending { it.points }.thenBy { it.name }),
            invites.opensAccounts(userId),
            rivals.of(userId), runs.shares(userId), runs.of(userId), cheers = runs.cheered(userId), crew = crew, crews = if (crew == null) crews.open(userId) else emptyList(),
            racing = runs.racing(userId), battles = battles.of(userId), opponents = battles.opponents(userId),
            live = live.of(userId), relay = relays.of(userId), bets = bets.of(userId),
            sharesBirthday = birthdays.shares(userId), wishes = birthdays.wishes(userId),
        )
    }

    fun season(userId: UUID): SeasonEndDto {
        val today = clock.instant().toKotlinInstant().toLocalDateTime(points.zone(userId)).date
        val over = Season.of(Season.of(today).start.minus(DatePeriod(days = 1)))
        val all = listOf(userId to repo.name(userId)) + repo.of(userId)
        val best = all.associate { (id, _) -> id to points.best(id, over) }
        val runners = all.map { (id, name) -> SeasonRunnerDto(name, best.getValue(id), you = id == userId) }.filter { it.points > 0 }.sortedWith(compareByDescending<SeasonRunnerDto> { it.points }.thenBy { it.name })
        return SeasonEndDto(over.start, runners, awards.of(userId, over, all, best, points.zone(userId)))
    }

    fun add(userId: UUID, code: String): FriendsDto {
        invites.use(code, userId, "code")
        return of(userId)
    }

    @Transactional
    fun remove(userId: UUID, friendId: UUID): FriendsDto {
        if (!repo.part(userId, friendId)) throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Friend not found")
        return of(userId)
    }
}

@RestController
class FriendsController(
    private val friends: FriendsService,
    private val invites: Invites,
    private val rivals: Rivals,
    private val runs: FriendRuns,
    private val crews: Crews,
    private val battles: Battles,
    private val live: LiveRuns,
    private val relays: Relays,
    private val bets: Bets,
    private val birthdays: Birthdays,
    private val awards: SeasonAwards,
) {
    @GetMapping(ApiPaths.FRIENDS)
    fun all(@AuthenticationPrincipal jwt: Jwt): FriendsDto = friends.of(jwt.userId())

    @PostMapping(ApiPaths.FRIENDS)
    fun add(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: AddFriendRequest): FriendsDto = friends.add(jwt.userId(), request.code)

    @DeleteMapping(ApiPaths.FRIEND)
    fun remove(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): FriendsDto = friends.remove(jwt.userId(), id)

    @PutMapping(ApiPaths.FRIENDS_RIVAL)
    fun rival(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: RivalRequest): FriendsDto = after(jwt) { rivals.pick(it, request.id?.let { id -> id(id, "Friend") }) }

    @PutMapping(ApiPaths.FRIENDS_SHARING)
    fun share(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: RunSharingRequest): FriendsDto = after(jwt) { runs.share(it, request.sharing, request.racing) }

    @PutMapping(ApiPaths.FRIENDS_BIRTHDAY)
    fun shareBirthday(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: BirthdaySharingRequest): FriendsDto = after(jwt) { birthdays.share(it, request.sharing) }

    @PostMapping(ApiPaths.FRIENDS_WISH)
    fun wish(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): FriendsDto = after(jwt) { birthdays.wish(it, id) }

    @GetMapping(ApiPaths.FRIENDS_SEASON)
    fun season(@AuthenticationPrincipal jwt: Jwt): SeasonEndDto = friends.season(jwt.userId())

    @GetMapping(ApiPaths.FRIENDS_AWARDS)
    fun awards(@AuthenticationPrincipal jwt: Jwt): WonAwardsDto = awards.won(jwt.userId())

    @PutMapping(ApiPaths.FRIENDS_CHEER)
    fun cheer(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: CheerRequest): FriendsDto = after(jwt) { runs.cheer(it, id, request.on) }

    @PostMapping(ApiPaths.FRIENDS_RUN_COMMENTS)
    fun say(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: CommentRequest): FriendsDto = after(jwt) { runs.say(it, id, request.text) }

    @DeleteMapping(ApiPaths.FRIENDS_COMMENT)
    fun unsay(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): FriendsDto = after(jwt) { runs.unsay(it, id) }

    @GetMapping(ApiPaths.FRIENDS_GHOST)
    fun ghost(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): GhostDto = runs.ghost(jwt.userId(), id)

    @GetMapping(ApiPaths.ACTIVITY_GHOST)
    fun ownGhost(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): GhostDto = runs.own(jwt.userId(), id)

    @GetMapping(ApiPaths.ACTIVITY_REPLAYS)
    fun replays(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ReplaysDto = runs.replays(jwt.userId(), id)

    @PostMapping(ApiPaths.FRIENDS_BATTLES)
    fun askBattle(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: BattleRequest): FriendsDto = after(jwt) { battles.ask(it, id(request.crewId, "Crew")) }

    @PutMapping(ApiPaths.FRIENDS_BATTLE)
    fun answerBattle(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: BattleAnswerRequest): FriendsDto = after(jwt) { battles.answer(it, id, request.yes) }

    @PostMapping(ApiPaths.FRIENDS_LIVE)
    fun live(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: LiveUpdateRequest): LiveAnswerDto = live.update(jwt.userId(), request)

    @PostMapping(ApiPaths.FRIENDS_LIVE_CHEERS)
    fun shout(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: LiveCheerRequest): FriendsDto = after(jwt) { live.cheer(it, id, request.cheer) }

    @PostMapping(ApiPaths.FRIENDS_RELAY)
    fun startRelay(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: RelayRequest): FriendsDto = after(jwt) { relays.start(it, request.legM) }

    @DeleteMapping(ApiPaths.FRIENDS_RELAY)
    fun stopRelay(@AuthenticationPrincipal jwt: Jwt): FriendsDto = after(jwt) { relays.stop(it) }

    @PostMapping(ApiPaths.FRIENDS_BETS)
    fun askBet(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: BetRequest): FriendsDto = after(jwt) { bets.ask(it, id(request.friendId, "Friend"), request.meters, request.until) }

    @PutMapping(ApiPaths.FRIENDS_BET)
    fun answerBet(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody request: BetAnswerRequest): FriendsDto = after(jwt) { bets.answer(it, id, request.yes) }

    @PostMapping(ApiPaths.FRIENDS_CREW)
    fun startCrew(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: NewCrewRequest): FriendsDto = after(jwt) { crews.start(it, request.name) }

    @PutMapping(ApiPaths.FRIENDS_CREW)
    fun crew(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: CrewRequest): FriendsDto = after(jwt) { user ->
        val crew = request.id
        if (crew == null) crews.leave(user) else crews.join(user, id(crew, "Crew"))
    }

    private fun after(jwt: Jwt, change: (UUID) -> Unit): FriendsDto {
        change(jwt.userId())
        return friends.of(jwt.userId())
    }

    private fun id(text: String, what: String): UUID =
        runCatching { UUID.fromString(text) }.getOrElse { throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found") }

    @PostMapping(ApiPaths.FRIENDS_INVITES)
    @ResponseStatus(HttpStatus.CREATED)
    fun invite(@AuthenticationPrincipal jwt: Jwt): InviteDto = invites.make(jwt.userId())
}
