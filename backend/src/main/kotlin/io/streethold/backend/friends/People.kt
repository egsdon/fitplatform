package io.streethold.backend.friends

import io.streethold.backend.account.ProfilePhotos
import io.streethold.backend.common.ApiException
import io.streethold.backend.common.toOffsetDateTime
import io.streethold.backend.common.uuid
import io.streethold.backend.common.userId
import io.streethold.backend.rank.RunnerPoints
import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.error.ErrorCodes
import io.streethold.contracts.api.friends.Audience
import io.streethold.contracts.api.friends.FollowRule
import io.streethold.contracts.api.friends.FollowState
import io.streethold.contracts.api.friends.PeopleDto
import io.streethold.contracts.api.friends.PersonDto
import io.streethold.contracts.api.friends.PersonRowDto
import io.streethold.contracts.api.friends.PrivacyDto
import jakarta.servlet.http.HttpServletResponse
import java.sql.ResultSet
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Who follows whom, their pages, and finding someone by name or username. Two who follow each other are friends. */
/** Published once there is a notice for [userId]. */
data class Noticed(val userId: UUID)

@Service
class People(private val jdbc: JdbcClient, private val friends: FriendRepository, private val runs: FriendRuns, private val points: RunnerPoints, private val clock: Clock, private val events: ApplicationEventPublisher) {
    private fun now() = clock.instant().toKotlinInstant().toOffsetDateTime()

    fun find(userId: UUID, q: String): PeopleDto {
        val words = q.trim().removePrefix("@").lowercase()
        if (words.length !in LEAST..MOST_LETTERS) return PeopleDto()
        // The start of any word of the name, with or without its accents.
        val pattern = words.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        return rows(
            userId,
            """
            p.user_id <> :u and (p.findable or m.user_id is not null or t.user_id is not null)
            and (${plain("p.display_name")} like ${plain(":q")} or ${plain("p.display_name")} like '% ' || ${plain(":q")} or a.username like :q)
            order by (m.accepted is true) desc, lower(p.display_name), p.user_id limit $FOUND
            """,
            mapOf("q" to pattern),
        )
    }

    fun followers(userId: UUID, of: UUID): PeopleDto {
        if (!sees(userId, of)) throw missing()
        return rows(userId, "exists (select 1 from follow x where x.user_id = p.user_id and x.followed_id = :of and x.accepted) order by lower(p.display_name), p.user_id limit $LISTED", mapOf("of" to of))
    }

    fun following(userId: UUID, of: UUID): PeopleDto {
        if (!sees(userId, of)) throw missing()
        return rows(userId, "exists (select 1 from follow x where x.followed_id = p.user_id and x.user_id = :of and x.accepted) order by lower(p.display_name), p.user_id limit $LISTED", mapOf("of" to of))
    }

    /** Those who wait for an answer, the first one first, and who followed by themselves lately. */
    fun requests(userId: UUID): PeopleDto = rows(userId, "t.accepted is false order by t.since, p.user_id limit $LISTED").copy(
        newFollowers = rows(
            userId, "t.accepted and not t.known and t.since > :from order by t.since desc, p.user_id limit $FOUND",
            mapOf("from" to (clock.instant().toKotlinInstant() - PeopleDto.NEW_DAYS.days).toOffsetDateTime()),
        ).people,
    )

    fun page(userId: UUID, id: UUID): PersonDto {
        val person = rows(userId, "p.user_id = :id", mapOf("id" to id)).people.firstOrNull() ?: throw missing()
        val open = sees(userId, id)
        fun count(sql: String) = jdbc.sql("select count(*) from follow where accepted and $sql").param("id", id).query(Int::class.java).single()
        val now = if (open) points.of(id) else null
        val privacy = privacy(id)
        val counted = open || !privacy.closed()
        return PersonDto(
            person, asksYou = accepted(id, userId) == false, followers = if (counted) count("followed_id = :id") else 0, following = if (counted) count("user_id = :id") else 0, open = open, private = privacy.closed(), canFollow = privacy.follow != FollowRule.NOBODY,
            points = now?.month, held = now?.held, runs = if (person.you) emptyList() else runs.by(id, userId),
        )
    }

    @Transactional
    fun follow(userId: UUID, id: UUID): PersonDto {
        if (userId == id) throw missing()
        val before = page(userId, id)
        if (before.person.follow != FollowState.NONE) return before
        if (privacy(id).follow == FollowRule.NOBODY) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "They take no new followers")
        val waiting = jdbc.sql("select count(*) from follow where user_id = :u and not accepted").param("u", userId).query(Int::class.java).single()
        if (waiting >= WAITING) throw ApiException(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Wait for some answers first")
        jdbc.sql(
            """
            insert into follow (user_id, followed_id, accepted, since, known) select :u, p.user_id, p.follow_rule = 'ANYONE', :now, false from user_profile p where p.user_id = :id
            on conflict do nothing
            """,
        ).param("u", userId).param("id", id).param("now", now()).update()
        befriend(userId, id)
        events.publishEvent(Noticed(id))
        return page(userId, id)
    }

    /** Also takes back a request. */
    @Transactional
    fun unfollow(userId: UUID, id: UUID): PersonDto {
        drop(userId, id)
        return page(userId, id)
    }

    /** [id] no longer follows [userId]. */
    @Transactional
    fun removeFollower(userId: UUID, id: UUID): PersonDto {
        drop(id, userId)
        return page(userId, id)
    }

    @Transactional
    fun answer(userId: UUID, id: UUID, yes: Boolean): PeopleDto {
        val sql = if (yes) "update follow set accepted = true, since = :now, known = true" else "delete from follow"
        val answered = jdbc.sql("$sql where user_id = :id and followed_id = :u and not accepted").param("id", id).param("u", userId).apply { if (yes) param("now", now()) }.update()
        if (answered == 0) throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Request not found")
        if (yes) {
            befriend(userId, id)
            events.publishEvent(Noticed(id))
        }
        return requests(userId)
    }

    fun privacy(userId: UUID): PrivacyDto = jdbc.sql("select runs_for, findable, photo_shown, follow_rule, show_map from user_profile where user_id = :u").param("u", userId)
        .query { rs, _ -> PrivacyDto(Audience.valueOf(rs.getString("runs_for")), rs.getBoolean("findable"), rs.getBoolean("photo_shown"), FollowRule.valueOf(rs.getString("follow_rule")), rs.getBoolean("show_map")) }.single()

    @Transactional
    fun change(userId: UUID, to: PrivacyDto): PrivacyDto {
        jdbc.sql("update user_profile set runs_for = :r, findable = :f, photo_shown = coalesce(cast(:p as boolean), photo_shown), follow_rule = coalesce(cast(:w as text), follow_rule), share_routes = share_routes and :r <> 'ME', show_map = coalesce(cast(:m as boolean), show_map) where user_id = :u").param("r", to.runs.name).param("f", to.findable).param("p", to.photo).param("w", to.follow?.name).param("m", to.map).param("u", userId).update()
        // Whoever waited needs no yes any more.
        if (to.follow == FollowRule.ANYONE) requests(userId).people.forEach { answer(userId, UUID.fromString(it.id), yes = true) }
        return privacy(userId)
    }

    /** The key of their picture; null without one, or when they keep it to themselves. */
    fun photo(userId: UUID, id: UUID): String? {
        if (rows(userId, "p.user_id = :id", mapOf("id" to id)).people.isEmpty()) throw missing()
        return jdbc.sql("select ${ProfilePhotos.SHOWN} from user_profile p where p.user_id = :id").param("id", id).query { rs, _ -> listOf(rs.getString("photo_key")) }.single().single()
    }

    /** Null when [a] neither follows [b] nor asked to. */
    private fun accepted(a: UUID, b: UUID): Boolean? =
        jdbc.sql("select accepted from follow where user_id = :a and followed_id = :b").param("a", a).param("b", b).query(Boolean::class.java).optional().orElse(null)

    /** More than the name and the counts. */
    private fun sees(userId: UUID, id: UUID): Boolean {
        if (userId == id) return true
        if (rows(userId, "p.user_id = :id", mapOf("id" to id)).people.isEmpty()) return false
        return privacy(id).runs == Audience.EVERYONE || accepted(userId, id) == true
    }

    private fun befriend(a: UUID, b: UUID) {
        if (accepted(a, b) == true && accepted(b, a) == true) friends.join(a, b, clock.instant().toKotlinInstant())
    }

    private fun drop(follower: UUID, followed: UUID) {
        jdbc.sql("delete from follow where user_id = :a and followed_id = :b").param("a", follower).param("b", followed).update()
        jdbc.sql("delete from friendship where (user_id = :a and friend_id = :b) or (user_id = :b and friend_id = :a)").param("a", follower).param("b", followed).update()
    }

    /** People as [userId] sees them: never someone blocked, either way round. m is what they are to them, t the other way. */
    private fun rows(userId: UUID, where: String, params: Map<String, Any> = emptyMap()): PeopleDto = PeopleDto(
        jdbc.sql(
            """
            select p.user_id, p.display_name, ${ProfilePhotos.SHOWN}, m.accepted as mine, t.accepted as theirs, a.username from user_profile p join user_account a on a.id = p.user_id
            left join follow m on m.user_id = :u and m.followed_id = p.user_id left join follow t on t.user_id = p.user_id and t.followed_id = :u
            where not exists (select 1 from user_block b where (b.user_id = :u and b.blocked_id = p.user_id) or (b.user_id = p.user_id and b.blocked_id = :u)) and $where
            """,
        ).params(params).param("u", userId).query { rs, _ -> rs.row(userId) }.list(),
    )

    private fun ResultSet.row(userId: UUID) = PersonRowDto(
        uuid("user_id").toString(), getString("display_name"), you = uuid("user_id") == userId,
        follow = when (getObject("mine")) { null -> FollowState.NONE; true -> FollowState.FOLLOWING; else -> FollowState.ASKED },
        followsYou = getObject("theirs") == true, photo = getString("photo_key")?.let(ProfilePhotos::tag), username = getString("username"),
    )

    private fun missing() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Person not found")

    private companion object {
        const val LEAST = 2
        const val MOST_LETTERS = 60
        const val FOUND = 30
        const val LISTED = 500

        /** Requests of one person without an answer. */
        const val WAITING = 100

        fun plain(sql: String) = "translate(lower($sql), 'ëçéèêáàâäíîóôöúüñšžčćđ', 'eceeeaaaaiiooouunszccd')"
    }
}

@RestController
class PeopleController(private val people: People, private val photos: ProfilePhotos) {
    @GetMapping(ApiPaths.PEOPLE)
    fun find(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "") q: String): PeopleDto = people.find(jwt.userId(), q)

    @GetMapping(ApiPaths.PEOPLE_PRIVACY)
    fun privacy(@AuthenticationPrincipal jwt: Jwt): PrivacyDto = people.privacy(jwt.userId())

    @PutMapping(ApiPaths.PEOPLE_PRIVACY)
    fun changePrivacy(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: PrivacyDto): PrivacyDto = people.change(jwt.userId(), request)

    @GetMapping(ApiPaths.PEOPLE_REQUESTS)
    fun requests(@AuthenticationPrincipal jwt: Jwt): PeopleDto = people.requests(jwt.userId())

    @PutMapping(ApiPaths.PEOPLE_REQUEST)
    fun accept(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PeopleDto = people.answer(jwt.userId(), id, yes = true)

    @DeleteMapping(ApiPaths.PEOPLE_REQUEST)
    fun decline(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PeopleDto = people.answer(jwt.userId(), id, yes = false)

    @GetMapping(ApiPaths.PERSON)
    fun person(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PersonDto = people.page(jwt.userId(), id)

    @GetMapping(ApiPaths.PERSON_PHOTO)
    fun photo(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: UUID,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?,
        response: HttpServletResponse,
    ) = photos.send(people.photo(jwt.userId(), id), ifNoneMatch, response)

    @PutMapping(ApiPaths.PERSON_FOLLOW)
    fun follow(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PersonDto = people.follow(jwt.userId(), id)

    @DeleteMapping(ApiPaths.PERSON_FOLLOW)
    fun unfollow(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PersonDto = people.unfollow(jwt.userId(), id)

    @DeleteMapping(ApiPaths.PERSON_FOLLOWER)
    fun removeFollower(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PersonDto = people.removeFollower(jwt.userId(), id)

    @GetMapping(ApiPaths.PERSON_FOLLOWERS)
    fun followers(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PeopleDto = people.followers(jwt.userId(), id)

    @GetMapping(ApiPaths.PERSON_FOLLOWING)
    fun following(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PeopleDto = people.following(jwt.userId(), id)
}
