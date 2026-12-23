package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.rank.RunnerPoints
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.rank.Birthday
import java.time.Clock
import java.util.UUID
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Friends' birthdays, of those who let friends know: that it is today by their own clock, never the date or the age. */
@Service
class Birthdays(private val jdbc: JdbcClient, private val points: RunnerPoints, private val clock: Clock) {
    private fun today(userId: UUID): LocalDate = clock.instant().toKotlinInstant().toLocalDateTime(points.zone(userId)).date

    /** Null without a birth date. */
    fun shares(userId: UUID): Boolean? = jdbc.sql("select share_birthday from user_profile where user_id = :u and birth_date is not null")
        .param("u", userId).query(Boolean::class.java).optional().orElse(null)

    fun share(userId: UUID, on: Boolean) {
        jdbc.sql("update user_profile set share_birthday = :on where user_id = :u").param("on", on).param("u", userId).update()
    }

    /** The friends whose birthday it is, each with whether [userId] wished them a happy one. */
    fun of(userId: UUID): Map<UUID, Boolean> = jdbc.sql(
        "select p.user_id, p.birth_date from friendship f join user_profile p on p.user_id = f.friend_id where f.user_id = :u and p.share_birthday and p.birth_date is not null",
    ).param("u", userId).query { rs, _ -> rs.uuid("user_id") to rs.getObject("birth_date", java.time.LocalDate::class.java).toKotlinLocalDate() }.list()
        .filter { (id, born) -> Birthday.on(born, today(id)) }
        .associate { (id, _) ->
            id to (jdbc.sql("select count(*) from birthday_wish where user_id = :f and from_id = :u and day = :day")
                .param("f", id).param("u", userId).param("day", today(id).toJavaLocalDate()).query(Int::class.java).single() > 0)
        }

    /** Who wished [userId] a happy birthday, for a day longer than it lasts. */
    fun wishes(userId: UUID): List<String> = jdbc.sql(
        "select p.display_name from birthday_wish w join user_profile p on p.user_id = w.from_id where w.user_id = :u and w.day >= :since order by w.at, w.from_id",
    ).param("u", userId).param("since", today(userId).minus(DatePeriod(days = 1)).toJavaLocalDate()).query(String::class.java).list().filterNotNull()

    @Transactional
    fun wish(userId: UUID, friendId: UUID) {
        if (friendId !in of(userId)) throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "It isn't their birthday")
        jdbc.sql("insert into birthday_wish (user_id, from_id, day, at) values (:f, :u, :day, :at) on conflict do nothing")
            .param("f", friendId).param("u", userId).param("day", today(friendId).toJavaLocalDate()).param("at", java.time.OffsetDateTime.now(clock)).update()
    }
}
