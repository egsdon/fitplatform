package io.fitplatform.backend.progress

import io.fitplatform.backend.coach.AthleteSnapshotBuilder
import io.fitplatform.backend.coach.DatedActivity
import io.fitplatform.backend.coach.EffortInput
import io.fitplatform.backend.coach.EnteredResult
import io.fitplatform.backend.coach.RaceDone
import io.fitplatform.backend.integration.garmin.GarminVo2max
import io.fitplatform.backend.training.monday
import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.GarminVo2maxDto
import io.fitplatform.contracts.api.progress.LoadPointDto
import io.fitplatform.contracts.api.progress.PredictionDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
import io.fitplatform.contracts.api.progress.Vo2maxPointDto
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toKotlinLocalDate

class ProgressInput(
    val today: LocalDate,
    val weeks: Int,
    /** Every sport, from [ProgressBuilder.LOAD_WARM_UP_DAYS] before the first week to today. */
    val activities: List<DatedActivity>,
    /** Best efforts of runs measured outdoors, from [AthleteSnapshotBuilder.EFFORT_DAYS] before the first week to today. */
    val efforts: List<EffortInput>,
    val races: List<RaceDone>,
    val entered: List<EnteredResult>,
    val records: List<PersonalRecordDto>,
    /** Garmin's own, oldest first, from [AthleteSnapshotBuilder.EFFORT_DAYS] before the first week to today. */
    val garminVo2max: List<GarminVo2max> = emptyList(),
    val garminPredictions: List<GarminPredictionDto> = emptyList(),
)

/** Progress by fixed rules, from what was recorded: the same rules and methods as the athlete snapshot. */
object ProgressBuilder {
    /** Days of load before the first week, so fitness has built up by then instead of starting from zero. */
    const val LOAD_WARM_UP_DAYS = 90

    fun build(input: ProgressInput): ProgressDto {
        val thisWeek = monday(input.today)
        val starts = (input.weeks - 1 downTo 0).map { thisWeek.minus(7 * it, DateTimeUnit.DAY) }
        val first = starts.first()
        val days = input.activities.filter { it.date <= input.today }
        val runs = days.filter { it.activity.summary.sport == Sport.RUNNING }
        val weeks = starts.map { start -> week(start, runs.inWeek(start), days.inWeek(start)) }

        val notes = mutableMapOf<String, String>()
        weeks.sumOf { it.incomplete }.takeIf { it > 0 }?.let {
            notes["weeks"] = "$it run${if (it == 1) " has" else "s have"} no time or no distance, and ${if (it == 1) "is" else "are"} left out of that total."
        }

        val load = load(days, first, input.today, notes)

        val vo2max = starts.mapNotNull { start ->
            val on = minOf(start.plus(6, DateTimeUnit.DAY), input.today)
            AthleteSnapshotBuilder.fitness(on, input.efforts, input.races, input.entered)?.let { (f, _) -> Vo2maxPointDto(start, round1(f.vo2max)) }
        }
        if (vo2max.isEmpty()) notes["vo2max"] = "No outdoor run of a mile or longer, race or entered result in these weeks or the 12 before."

        val current = AthleteSnapshotBuilder.fitness(input.today, input.efforts, input.races, input.entered)
        if (current == null) notes["predictions"] = "Needs an outdoor run of a mile or longer, a race or an entered result in the last 12 weeks."

        return ProgressDto(
            asOf = input.today,
            weeks = weeks,
            consistency = consistency(weeks),
            load = load,
            vo2max = vo2max,
            garminVo2max = garminVo2max(input.garminVo2max, starts, input.today),
            garminPredictions = input.garminPredictions,
            predictions = current?.let { (f, _) -> ProgressDto.PREDICTED.map { PredictionDto(it, f.predictSeconds(it)) } }.orEmpty(),
            predictionSource = current?.second?.note,
            records = input.records,
            notes = notes,
        )
    }

    /** Garmin only sends a value when it changes something, so one stands until the next, for as long as an effort counts. */
    private fun garminVo2max(values: List<GarminVo2max>, starts: List<LocalDate>, today: LocalDate): GarminVo2maxDto? {
        val byDay = values.map { it.day.toKotlinLocalDate() to it }
        fun asOf(day: LocalDate) = byDay.lastOrNull { (d, _) -> d <= day && d > day.minus(AthleteSnapshotBuilder.EFFORT_DAYS, DateTimeUnit.DAY) }
        val (on, newest) = asOf(today) ?: return null
        val weeks = starts.mapNotNull { s -> asOf(minOf(s.plus(6, DateTimeUnit.DAY), today))?.let { (_, v) -> Vo2maxPointDto(s, v.best) } }
        return GarminVo2maxDto(newest.value, newest.precise, on, weeks)
    }

    private fun List<DatedActivity>.inWeek(start: LocalDate) = filter { it.date >= start && it.date <= start.plus(6, DateTimeUnit.DAY) }

    private fun week(start: LocalDate, runs: List<DatedActivity>, all: List<DatedActivity>): ProgressWeekDto {
        val list = runs.map { it.activity }
        val both = list.filter { AthleteSnapshotBuilder.time(it) != null && (it.summary.distanceM ?: 0.0) > 0 }
        val loads = all.mapNotNull { it.activity.summary.trainingLoad?.value }
        return ProgressWeekDto(
            startsOn = start,
            runs = list.size,
            seconds = list.mapNotNull(AthleteSnapshotBuilder::time).sum().roundToInt().toDouble(),
            meters = list.mapNotNull { it.summary.distanceM }.sum().roundToInt().toDouble(),
            paceSecondsPerKm = both.takeIf { it.isNotEmpty() }?.let { b ->
                (b.sumOf { AthleteSnapshotBuilder.time(it)!! } / b.sumOf { it.summary.distanceM!! } * 1000).roundToInt().toDouble()
            },
            incomplete = list.count { AthleteSnapshotBuilder.time(it) == null || it.summary.distanceM == null },
            load = loads.takeIf { it.isNotEmpty() }?.sum()?.roundToInt()?.toDouble(),
        )
    }

    /** Weeks with running; streaks run up to last week, and count this week once it has a run. */
    fun consistency(weeks: List<ProgressWeekDto>): ConsistencyDto {
        val full = weeks.dropLast(1)
        val ran = weeks.map { it.runs > 0 }
        var longest = 0
        var run = 0
        ran.forEach { r -> run = if (r) run + 1 else 0; longest = maxOf(longest, run) }
        val upTo = if (ran.lastOrNull() == true) ran else ran.dropLast(1)
        return ConsistencyDto(
            weeksWithRunning = full.count { it.runs > 0 },
            fullWeeks = full.size,
            currentStreakWeeks = upTo.takeLastWhile { it }.size,
            longestStreakWeeks = longest,
        )
    }

    /** Fitness (42-day average) and fatigue (7-day) of daily load, and form, from [first] to [today]. */
    private fun load(days: List<DatedActivity>, first: LocalDate, today: LocalDate, notes: MutableMap<String, String>): List<LoadPointDto> {
        val from = first.minus(LOAD_WARM_UP_DAYS, DateTimeUnit.DAY)
        val window = days.filter { it.date >= from }
        val byDay = window.mapNotNull { a -> a.activity.summary.trainingLoad?.value?.let { a.date to it } }
            .groupBy({ it.first }, { it.second }).mapValues { (_, v) -> v.sum() }
        if (byDay.isEmpty()) {
            notes["load"] = if (window.isEmpty()) "No activities in these weeks." else "This needs activities with heart rate, and your highest heart rate in Profile."
            return emptyList()
        }
        val withoutLoad = window.count { it.date >= first && it.activity.summary.trainingLoad == null }
        listOfNotNull(
            if (withoutLoad > 0) "$withoutLoad activit${if (withoutLoad == 1) "y" else "ies"} without heart rate count${if (withoutLoad == 1) "s" else ""} as 0." else null,
            if (window.none { it.date < first.minus(42, DateTimeUnit.DAY) }) "Fitness starts low here: there is little history before these weeks." else null,
        ).joinToString(" ").takeIf { it.isNotEmpty() }?.let { notes["load"] = it }

        var fitness = 0.0
        var fatigue = 0.0
        return generateSequence(from) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= today }.mapNotNull { d ->
            val l = byDay[d] ?: 0.0
            fitness += (l - fitness) / AthleteSnapshotBuilder.FITNESS_DAYS
            fatigue += (l - fatigue) / AthleteSnapshotBuilder.FATIGUE_DAYS
            if (d < first) null else LoadPointDto(d, round1(fitness), round1(fatigue), round1(fitness - fatigue))
        }.toList()
    }

    private fun round1(v: Double) = (v * 10).roundToInt() / 10.0
}
