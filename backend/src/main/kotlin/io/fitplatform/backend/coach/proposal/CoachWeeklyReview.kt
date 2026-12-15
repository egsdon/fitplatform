package io.fitplatform.backend.coach.proposal

import io.fitplatform.backend.coach.CoachProperties
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.effectiveStatus
import io.fitplatform.contracts.api.plan.PlanStatus
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toLocalDateTime
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.UUID
import kotlin.time.Instant

/**
 * The Monday-morning review: from [CoachProperties.weeklyReviewHour] on Monday, in each person's own time zone, the
 * coach reviews the week of everyone with an active plan, as if they had asked. Its proposal waits on the Coach tab
 * like any other. Nothing runs while no model is set up, and nobody who already asked that day is asked again.
 *
 * Each week is claimed first, so servers running side by side never review someone twice. A review the model
 * couldn't give is given back, to be tried the next hour; the daily limit on reviews bounds how often.
 */
@Service
class CoachWeeklyReview(
    private val reviews: CoachReviewService,
    private val properties: CoachProperties,
    private val support: TrainingSupport,
    private val plans: PlanRepository,
    private val coach: CoachRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Reviews everyone whose review is due at [now]; returns who was reviewed. */
    fun runDue(now: Instant): List<UUID> {
        if (!reviews.connected) return emptyList()
        return coach.activePlanUsers().filter { userId ->
            runCatching { reviewIfDue(userId, now) }
                .onFailure { log.error("Monday review of {} failed", userId, it) }
                .getOrDefault(false)
        }
    }

    private fun reviewIfDue(userId: UUID, now: Instant): Boolean {
        val zone = support.userTime(userId).zone
        val monday = dueMonday(now.toLocalDateTime(zone), properties.weeklyReviewHour) ?: return false
        val plan = plans.currentPlan(userId) ?: return false
        if (effectiveStatus(plan, monday) != PlanStatus.ACTIVE) return false
        if (!coach.claimWeek(userId, monday, now)) return false
        if (coach.reviewedSince(userId, monday.atStartOfDayIn(zone))) {
            coach.finishWeek(userId, monday, ASKED)
            return false
        }
        return try {
            reviews.review(userId)
            coach.finishWeek(userId, monday, REVIEWED)
            true
        } catch (e: ApiException) {
            // No answer that kept to the rules this time: try again later. Anything else (enough reviews today) stays.
            if (e.status == HttpStatus.BAD_GATEWAY) coach.releaseWeek(userId, monday) else coach.finishWeek(userId, monday, e.code)
            log.warn("Monday review of {}: {}", userId, e.message)
            false
        } catch (e: Exception) {
            coach.releaseWeek(userId, monday)
            throw e
        }
    }

    companion object {
        const val REVIEWED = "REVIEWED"
        const val ASKED = "ASKED"

        /** The Monday whose review is due at the local time [local]: on Mondays from [hour] o'clock; otherwise null. */
        fun dueMonday(local: LocalDateTime, hour: Int): LocalDate? =
            local.date.takeIf { it.dayOfWeek == DayOfWeek.MONDAY && local.hour >= hour }
    }
}

/** Runs [CoachWeeklyReview] every hour, unless `fitplatform.coach.weekly-review` is false. */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty(name = ["fitplatform.coach.weekly-review"], matchIfMissing = true)
class CoachWeeklyReviewSchedule(private val weekly: CoachWeeklyReview, private val clock: Clock) {
    @Scheduled(cron = "0 7 * * * *")
    fun run() {
        weekly.runDue(clock.instant().toKotlinInstant())
    }
}
