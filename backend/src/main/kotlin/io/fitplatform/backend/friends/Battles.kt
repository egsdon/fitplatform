package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.friends.CrewBattleDto
import io.fitplatform.contracts.api.friends.CrewBattleState
import io.fitplatform.contracts.api.friends.CrewChoiceDto
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Crew against crew: one asks, the other says yes, and the next whole week decides. */
@Service
class Battles(private val jdbc: JdbcClient, private val crews: Crews, private val clock: Clock) {
    private class Battle(val id: UUID, val crew: UUID, val other: UUID, val crewName: String, val otherName: String, val monday: LocalDate?, val share: Double?, val otherShare: Double?)

    fun of(userId: UUID): List<CrewBattleDto> {
        val mine = crews.mine(userId) ?: return emptyList()
        val thisMonday = crews.monday(userId)
        return battles(mine, thisMonday).map { b ->
            val asked = b.crew == mine
            val name = if (asked) b.otherName else b.crewName
            val monday = b.monday ?: return@map CrewBattleDto(b.id.toString(), name, if (asked) CrewBattleState.ASKED else CrewBattleState.INVITED)
            if (monday > thisMonday) return@map CrewBattleDto(b.id.toString(), name, CrewBattleState.COMING, monday)
            val (first, second) = shares(b, monday)
            CrewBattleDto(
                b.id.toString(), name, if (monday == thisMonday) CrewBattleState.RUNNING else CrewBattleState.DONE, monday,
                if (asked) first else second, if (asked) second else first,
            )
        }.sortedBy { ORDER.indexOf(it.state) }
    }

    /** Friends' crews with nothing going on between them and [userId]'s. */
    fun opponents(userId: UUID): List<CrewChoiceDto> {
        val mine = crews.mine(userId) ?: return emptyList()
        val thisMonday = crews.monday(userId)
        val busy = battles(mine, thisMonday).filter { it.monday == null || it.monday > thisMonday }.flatMap { listOf(it.crew, it.other) }.map { it.toString() }.toSet() + mine.toString()
        return crews.known(userId).filter { it.id !in busy }
    }

    /** Asks a crew; one that had asked already gets its yes. */
    @Transactional
    fun ask(userId: UUID, crew: UUID) {
        val mine = crews.mine(userId) ?: throw missing("Crew")
        hold(mine, crew)
        val theirs = battles(mine, crews.monday(userId)).firstOrNull { it.monday == null && it.crew == crew }
        if (theirs != null) return accept(userId, theirs)
        if (opponents(userId).none { it.id == crew.toString() }) throw missing("Crew")
        jdbc.sql("delete from crew_battle where crew_id = :c and other_id = :o and monday is null").param("c", mine).param("o", crew).update()
        jdbc.sql("insert into crew_battle (id, crew_id, other_id, asked_at) values (:id, :c, :o, :now)")
            .param("id", UUID.randomUUID()).param("c", mine).param("o", crew).param("now", now().toOffsetDateTime()).update()
    }

    @Transactional
    fun answer(userId: UUID, id: UUID, yes: Boolean) {
        val mine = crews.mine(userId) ?: throw missing("Battle")
        val asked = battles(mine, crews.monday(userId)).firstOrNull { it.id == id && it.monday == null } ?: throw missing("Battle")
        if (!yes) {
            jdbc.sql("delete from crew_battle where id = :id and monday is null").param("id", id).update()
            return
        }
        if (asked.other != mine) throw missing("Battle")
        hold(asked.crew, asked.other)
        accept(userId, asked)
    }

    private fun accept(userId: UUID, b: Battle) {
        val monday = crews.monday(userId).plus(DatePeriod(days = 7))
        val taken = jdbc.sql("select 1 from crew_battle where monday = :m and (crew_id in (:both) or other_id in (:both)) limit 1")
            .param("m", monday.toJavaLocalDate()).param("both", listOf(b.crew, b.other)).query(Int::class.java).optional().isPresent
        if (taken) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "One of the crews has a battle that week")
        if (jdbc.sql("update crew_battle set monday = :m where id = :id and monday is null").param("m", monday.toJavaLocalDate()).param("id", b.id).update() == 0) throw missing("Battle")
    }

    /** Until this is done, so that two answers at once can't give a crew two battles in a week. */
    private fun hold(a: UUID, b: UUID) {
        val there = jdbc.sql("select id from crew where id in (:both) order by id for update").param("both", listOf(a, b)).query { rs, _ -> rs.uuid("id") }.list()
        if (there.size < 2) throw missing("Crew")
    }

    /** Those still open, and the ones since last week. */
    private fun battles(crew: UUID, thisMonday: LocalDate): List<Battle> = jdbc.sql(
        """
        select b.id, b.crew_id, b.other_id, c.name as crew_name, o.name as other_name, b.monday, b.share, b.other_share
        from crew_battle b join crew c on c.id = b.crew_id join crew o on o.id = b.other_id
        where (b.crew_id = :c or b.other_id = :c) and (b.monday >= :since or b.monday is null and b.asked_at > :asked) order by b.asked_at desc
        """,
    ).param("c", crew).param("since", thisMonday.minus(DatePeriod(days = 7)).toJavaLocalDate()).param("asked", (now() - ASK_LASTS).toOffsetDateTime()).query { rs, _ ->
        Battle(
            rs.uuid("id"), rs.uuid("crew_id"), rs.uuid("other_id"), rs.getString("crew_name"), rs.getString("other_name"),
            rs.getObject("monday", java.time.LocalDate::class.java)?.toKotlinLocalDate(), rs.getObject("share") as Double?, rs.getObject("other_share") as Double?,
        )
    }.list()

    private fun shares(b: Battle, monday: LocalDate): Pair<Double, Double> {
        if (b.share != null && b.otherShare != null) return b.share to b.otherShare
        val now = crews.share(b.crew, monday) to crews.share(b.other, monday)
        // A day later it is over everywhere, and runs that were late are here.
        if (now().toLocalDateTime(TimeZone.UTC).date >= monday.plus(DatePeriod(days = 8))) {
            jdbc.sql("update crew_battle set share = :a, other_share = :b where id = :id and share is null").param("a", now.first).param("b", now.second).param("id", b.id).update()
        }
        return now
    }

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        val ASK_LASTS = 7.days
        val ORDER = listOf(CrewBattleState.INVITED, CrewBattleState.RUNNING, CrewBattleState.DONE, CrewBattleState.COMING, CrewBattleState.ASKED)
    }
}
