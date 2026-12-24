package io.fitplatform.backend.streets

import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.journey.City
import io.fitplatform.backend.journey.decodePolyline
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.AreaStreetDto
import io.fitplatform.contracts.api.streets.FadingStreetDto
import io.fitplatform.contracts.api.streets.StreetOwnerDto
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import io.fitplatform.contracts.api.streets.StreetToTakeDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TerritoryNewsDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.contracts.api.streets.WonAreaDto
import io.fitplatform.contracts.rank.PointRun
import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

class StreetRun(val id: UUID, val startAt: Instant, val lat: Double, val lng: Double, val change: Long, /** Too fast for anyone's legs all along: a ride or a drive saved as a run. */ val onFoot: Boolean = true)

/** What a run did in town: the pieces of street it went along, and where it began and ended. */
class RunStreets(val pieces: Set<Int>, val ends: List<Pair<Double, Double>>)

@Serializable
private class SavedStreet(val name: String? = null, val line: String)

/** What others never see: the way near where someone's runs start and end. */
object Doorstep {
    const val HIDDEN_M = 400.0

    /**
     * The middle of what is hidden, a way off from [lat], [lng]: always the same way for someone, so that it can't be
     * averaged away, and known to no one, so that the middle of the gap isn't their door.
     */
    fun around(userId: UUID, lat: Double, lng: Double): Pair<Double, Double> {
        val random = Random(userId.leastSignificantBits)
        val way = random.nextDouble(2 * Math.PI)
        val far = random.nextDouble(100.0, 250.0) / 111_320
        return lat + far * cos(way) to lng + far * sin(way) / cos(Math.toRadians(lat))
    }
}

@Repository
class StreetsRepository(private val jdbc: JdbcClient) {
    private val list = ListSerializer(SavedStreet.serializer())

    /** Every run outside, oldest first. */
    fun runs(userId: UUID): List<StreetRun> = jdbc.sql(
        """
        select id, start_at, start_lat, start_lng, change_seq, coalesce(avg_speed_mps, 0) <= ${PointRun.FASTEST_MPS} as on_foot from activity
        where user_id = :u and sport = 'RUNNING' and source <> 'MANUAL' and deleted_at is null and start_lat is not null and start_lng is not null
        order by start_at, id
        """,
    ).param("u", userId).query { rs, _ -> StreetRun(rs.uuid("id"), rs.instant("start_at"), rs.getDouble("start_lat"), rs.getDouble("start_lng"), rs.getLong("change_seq"), rs.getBoolean("on_foot")) }.list()

    fun shares(userId: UUID): Boolean =
        jdbc.sql("select share_streets from user_profile where user_id = :u").param("u", userId).query(Boolean::class.java).optional().orElse(false)

    fun share(userId: UUID, on: Boolean) {
        jdbc.sql("update user_profile set share_streets = :on where user_id = :u").param("on", on).param("u", userId).update()
    }

    /** Everyone who plays, with their name. */
    fun sharers(): List<Pair<UUID, String>> =
        jdbc.sql("select user_id, display_name from user_profile where share_streets order by user_id").query { rs, _ -> rs.uuid("user_id") to rs.getString("display_name") }.list()

    /** When the town's streets came, or null while they aren't here. */
    fun since(cityId: String): Instant? =
        jdbc.sql("select fetched_at from town_streets where city_id = :c and streets is not null").param("c", cityId).query { rs, _ -> rs.instant("fetched_at") }.optional().orElse(null)

    /** The town's streets, or null while they aren't here. */
    fun streets(cityId: String): List<Street>? =
        jdbc.sql("select streets from town_streets where city_id = :c and streets is not null").param("c", cityId)
            .query(String::class.java).optional().orElse(null)?.let { json -> ContractsJson.decodeFromString(list, json).map { Street(it.name, decodePolyline(it.line)) } }

    fun want(cityId: String, now: Instant) {
        jdbc.sql("insert into town_streets (city_id, next_try) values (:c, :now) on conflict do nothing").param("c", cityId).param("now", now.toOffsetDateTime()).update()
    }

    /** Towns to look up now, with how often it was tried. */
    fun due(now: Instant): List<Pair<String, Int>> =
        jdbc.sql("select city_id, attempts from town_streets where streets is null and next_try <= :now order by next_try limit 3").param("now", now.toOffsetDateTime())
            .query { rs, _ -> rs.getString("city_id") to rs.getInt("attempts") }.list()

    fun save(cityId: String, streets: List<Street>, now: Instant) {
        jdbc.sql("update town_streets set streets = cast(:s as jsonb), fetched_at = :now where city_id = :c")
            .param("s", ContractsJson.encodeToString(list, streets.map { SavedStreet(it.name, ActivityMetrics.encodePolyline(it.points)) })).param("now", now.toOffsetDateTime()).param("c", cityId).update()
    }

    /** What is known of these [runs] in a town, with its streets as they came at [since]. */
    fun passed(runs: Collection<UUID>, cityId: String, since: Instant): Map<UUID, RunStreets> = jdbc.sql(
        "select activity_id, pieces, ends from run_streets where activity_id = any(cast(:runs as uuid[])) and city_id = :c and since = :since and rules = ${StreetMap.RULES}",
    ).param("runs", runs.joinToString(",", "{", "}")).param("c", cityId).param("since", since.toOffsetDateTime()).query { rs, _ ->
        val ends = rs.getArray("ends").array as Array<*>
        rs.uuid("activity_id") to RunStreets(
            (rs.getArray("pieces").array as Array<*>).mapTo(HashSet()) { it as Int },
            ends.indices.step(2).map { ends[it] as Double to ends[it + 1] as Double },
        )
    }.list().toMap()

    /** Not for a run that was deleted meanwhile: the lock waits for that to be done, or lets it take this away too. */
    fun savePassed(run: UUID, cityId: String, since: Instant, passed: RunStreets) {
        jdbc.sql(
            """
            insert into run_streets (activity_id, city_id, since, rules, pieces, ends)
            select id, :c, :since, ${StreetMap.RULES}, cast(:pieces as integer[]), cast(:ends as double precision[]) from activity where id = :run and deleted_at is null for share
            on conflict (activity_id) do update set city_id = excluded.city_id, since = excluded.since, rules = excluded.rules, pieces = excluded.pieces, ends = excluded.ends
            """,
        ).param("run", run).param("c", cityId).param("since", since.toOffsetDateTime()).param("pieces", passed.pieces.sorted().joinToString(",", "{", "}"))
            .param("ends", passed.ends.flatMap { listOf(it.first, it.second) }.joinToString(",", "{", "}")).update()
    }

    fun failed(cityId: String, next: Instant) {
        jdbc.sql("update town_streets set attempts = attempts + 1, next_try = :next where city_id = :c").param("next", next.toOffsetDateTime()).param("c", cityId).update()
    }
}

/** Your town, street by street. */
@Service
class StreetsService(
    private val repo: StreetsRepository,
    private val activities: ActivityRepository,
    private val cities: Cities,
    private val source: StreetSource,
    private val props: StreetsProperties,
    private val clock: Clock,
    private val profiles: ProfileRepository,
    private val blocks: Blocks,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Answer(
        val runs: List<Pair<UUID, Long>>, val today: LocalDate, val dto: TownStreetsDto, val start: Pair<Double, Double>,
        val town: String, val plan: Plan, val work: Work,
    ) {
        /** Only for those who ask for a route: it takes as much room as the map. */
        val finder by lazy { RouteFinder(plan.streets) { street, meters -> plan.map.pieceAt(street, meters)?.let { it !in work.ran } ?: false } }
    }

    /** A town's streets, the same for all its runners. */
    private class Plan(val since: Instant, val streets: List<Street>) {
        val map = StreetMap(streets.map { it.points })
        val areas = TownAreas(streets, map)
        val byName: Map<String, List<Int>> = map.all.filter { streets[map.street(it)].name != null }.groupBy { streets[map.street(it)].name!! }
    }

    /** [ago]: the pieces run lately, each with how many days ago. [hidden]: those near where runs start and end, for no one else to see. */
    private class Work(val dto: TownStreetsDto, val ran: Set<Int>, val map: StreetMap, val whole: Map<String, Double>, val ago: Map<Int, Set<Int>>, val hidden: Set<Int>, val lately: List<Passage>)

    /** One run through town, [ago] days ago; [ends] are the pieces near where it began and ended. */
    private class Passage(val run: UUID, val at: Instant, val ago: Int, val pieces: Set<Int>, val ends: Set<Int>)

    private val looking = AtomicBoolean()

    /** Worked out again after a run came, changed or went, and each day. */
    private val answers = ConcurrentHashMap<UUID, Answer>()

    fun of(userId: UUID): TownStreetsDto {
        val dto = alone(userId)
        val mine = answers[userId]
        if (dto.status != StreetsStatus.READY || mine == null) return dto
        return dto.copy(territory = if (repo.shares(userId)) against(userId, mine) else dto.territory?.copy(areas = byMyself(userId, mine), news = news(userId, mine, emptyList())))
    }

    fun share(userId: UUID, on: Boolean): TownStreetsDto {
        repo.share(userId, on)
        return of(userId)
    }

    /** Who plays in the same town, and who holds each piece of street: as [userId] may see it. */
    private class Standing(val others: List<Player>, val owner: Map<Int, UUID>)

    private class Player(val id: UUID, val name: String, val slot: Int, val ago: Map<Int, Set<Int>>, /** Someone they shouldn't hear of. */ val unseen: Boolean, val lately: List<Passage>)

    private fun standing(userId: UUID, mine: Answer): Standing {
        // Who holds a street stays true; a name they shouldn't see is left out.
        val hidden = blocks.hidden(userId)
        val others = repo.sharers().filter { it.first != userId }.mapNotNull { (id, name) ->
            alone(id)
            answers[id]?.takeIf { it.town == mine.town }?.let { Triple(id, name, it.work) }
        }.mapIndexed { slot, (id, name, work) ->
            val unseen = id in hidden
            val doors = work.lately.flatMapTo(HashSet()) { it.ends }
            Player(id, if (unseen) "Someone" else name, slot, work.ago - work.hidden, unseen, work.lately.map { Passage(it.run, it.at, it.ago, it.pieces - doors, emptySet()) })
        }
        val owner = HashMap<Int, UUID>()
        for (piece in mine.work.ago.keys + others.flatMap { it.ago.keys }) {
            val here = others.mapNotNull { p -> p.ago[piece]?.let { p.id to it } } + listOfNotNull(mine.work.ago[piece]?.let { userId to it })
            owner[piece] = here.minWith(FIRST).first
        }
        return Standing(others, owner)
    }

    /** Theirs against everyone else's in the same town who plays too. */
    private fun against(userId: UUID, mine: Answer): TerritoryDto {
        val now = standing(userId, mine)
        val map = mine.work.map
        val held = mine.work.ago.filterKeys { now.owner[it] == userId }
        val streets = named(userId, mine, now)
        val others = now.others.map { p -> p to map.meters { now.owner[it] == p.id } }.sortedByDescending { it.second }
        val index = others.withIndex().associate { (i, o) -> o.first.id to i }
        val areas = areas(userId, mine, now.owner, streets, index)
        return territory(mine.plan.streets, map, mine.work.whole, held).copy(
            sharing = true,
            names = kept(mine.plan.streets, map, mine.work.whole, held).map { it.name }.sorted(),
            toTake = streets.values.filter { it.owner != null && it.owner != userId }
                .map { s -> StreetToTakeDto(s.name, others[index.getValue(s.owner!!)].first.name, s.days) }.sortedWith(compareBy({ it.days }, { it.name })),
            others = others.mapIndexed { i, (p, m) ->
                StreetOwnerDto(p.name, m, map.lines { now.owner[it] == p.id }.map(ActivityMetrics::encodePolyline), areas.count { it.owner == i }, p.slot)
            },
            areas = areas,
            news = news(userId, mine, now.others),
        )
    }

    /**
     * What the runs of the last days changed: for each, whose the areas it went through were with it and without it, on
     * its day. [userId]'s own tell all they won, those of others only what they took from [userId].
     */
    private fun news(userId: UUID, mine: Answer, others: List<Player>): List<TerritoryNewsDto> {
        val zone = zone(userId)
        val names = others.associate { it.id to it.name }
        val unseen = others.filter { it.unseen }.mapTo(HashSet()) { it.id }
        val all = (mine.work.lately.map { userId to it } + others.flatMap { p -> p.lately.map { p.id to it } }).sortedWith(compareBy({ it.second.at }, { it.second.run }))
        val through = HashMap<Int, MutableList<Int>>()
        all.forEachIndexed { i, (_, run) -> run.pieces.forEach { through.getOrPut(it) { ArrayList() } += i } }
        val map = mine.work.map

        /** Whose the area was after the runs up to [until], seen on the day of [run]. */
        fun holder(area: TownAreas.Area, run: Passage, until: Int): UUID? {
            val held = HashMap<UUID, Double>()
            for (piece in area.pieces) {
                val days = HashMap<UUID, MutableSet<Int>>()
                for (i in through[piece].orEmpty()) {
                    if (i > until) break
                    val (who, other) = all[i]
                    val before = other.ago - run.ago
                    if (before < TerritoryDto.DAYS) days.getOrPut(who) { HashSet() } += before
                }
                if (days.isNotEmpty()) held.merge(days.entries.map { it.key to it.value }.minWith(FIRST).first, map.length(piece), Double::plus)
            }
            return most(held)?.key
        }
        // An area taken back and forth is told once, for the last time it was lost.
        val told = HashSet<String>()
        return all.withIndex().reversed().asSequence().filter { (_, x) -> x.second.ago < TerritoryNewsDto.DAYS && x.first !in unseen }.mapNotNull { (i, x) ->
            val (who, run) = x
            val won = mine.plan.areas.of(run.pieces).mapNotNull { area ->
                val before = holder(area, run, i - 1)
                if (before == who || (who != userId && (before != userId || area.id in told)) || holder(area, run, i) != who) null
                else WonAreaDto(area.id, area.names.firstOrNull()?.first, if (who == userId) before?.let(names::get) else null)
            }
            if (who != userId) won.mapTo(told) { it.id }
            if (won.isEmpty()) null else TerritoryNewsDto(LocalDate.ofInstant(run.at.toJavaInstant(), zone).toKotlinLocalDate(), names[who], run.run.toString().takeIf { who == userId }, won)
        }.take(TerritoryNewsDto.MOST).toList()
    }

    /** Who holds the most, if it is enough for an area to be theirs. */
    private fun most(held: Map<UUID, Double>): Map.Entry<UUID, Double>? =
        held.entries.filter { it.value >= AreaDto.MIN_M }.sortedWith(compareByDescending<Map.Entry<UUID, Double>> { it.value }.thenBy { it.key }).firstOrNull()

    private fun byMyself(userId: UUID, mine: Answer): List<AreaDto> {
        val owner = mine.work.ago.mapValues { userId }
        return areas(userId, mine, owner, named(userId, mine, Standing(emptyList(), owner)), emptyMap())
    }

    /** A street with a name: whose most of it is, on how many days [days] it takes to have it, and who is one run away from it. */
    private class NamedStreet(val name: String, val owner: UUID?, val days: Int, val threat: String?)

    private fun named(userId: UUID, mine: Answer, now: Standing): Map<String, NamedStreet> {
        val map = mine.work.map
        val days = now.others.associate { it.id to it.ago }
        val ago = mine.work.ago
        // How many more days take each piece: one is enough where they are level, for being there last.
        fun missing(piece: Int): Int = when (val o = now.owner[piece]) {
            userId -> 0
            null -> 1
            else -> (days.getValue(o).getValue(piece).size - (ago[piece]?.size ?: 0)).coerceAtLeast(1)
        }
        return mine.plan.byName.mapValues { (street, pieces) ->
            val owner = pieces.filter { it in now.owner }.groupBy { now.owner.getValue(it) }.mapValues { (_, p) -> p.sumOf(map::length) }.maxByOrNull { it.value }?.key
            val half = mine.work.whole.getValue(street) / 2
            if (owner == userId) {
                val threat = now.others.firstOrNull { p -> pieces.filter { i -> p.ago[i]?.let { it.size + 1 >= (ago[i]?.size ?: 0) } == true }.sumOf(map::length) > half }
                return@mapValues NamedStreet(street, owner, 0, threat?.name)
            }
            var got = 0.0
            val enough = pieces.sortedBy(::missing).first { got += map.length(it); got > half }
            NamedStreet(street, owner, missing(enough).coerceAtLeast(1), null)
        }
    }

    /** The town's areas, and whose each is. [index]: where the others are in the list the phone gets. */
    private fun areas(userId: UUID, mine: Answer, owner: Map<Int, UUID>, streets: Map<String, NamedStreet>, index: Map<UUID, Int>): List<AreaDto> {
        val map = mine.work.map
        val left = kept(mine.plan.streets, map, mine.work.whole, mine.work.ago.filterKeys { owner[it] == userId }).associate { it.name to it.daysLeft }
        return mine.plan.areas.all.map { a ->
            val held = a.pieces.filter { it in owner }.groupBy { owner.getValue(it) }.mapValues { (_, p) -> p.sumOf(map::length) }
            val most = most(held)
            val inIt = a.names.take(AREA_STREETS).mapNotNull { (name, _) -> streets[name] }.map { s ->
                AreaStreetDto(s.name, s.owner == userId, index[s.owner], s.days, left[s.name].takeIf { s.owner == userId }, s.threat)
            }
            val yours = most?.key == userId
            AreaDto(
                a.id, a.names.firstOrNull()?.first, ActivityMetrics.encodePolyline(a.edge), a.meters.roundToInt(), (held[userId] ?: 0.0).roundToInt(), yours, index[most?.key], (most?.value ?: 0.0).roundToInt(),
                atRisk = yours && inIt.any { it.atRisk }, streets = inIt,
            )
        }
    }

    private fun alone(userId: UUID): TownStreetsDto {
        val runs = repo.runs(userId)
        if (runs.isEmpty()) return TownStreetsDto(StreetsStatus.NO_RUNS)
        val state = runs.map { it.id to it.change }
        val zone = zone(userId)
        val today = LocalDate.ofInstant(clock.instant(), zone)
        answers[userId]?.takeIf { it.runs == state && it.today == today }?.let { return it.dto }
        val town = town(runs)
        val plan = plan(town.id)
        if (plan == null) {
            repo.want(town.id, now())
            if (props.whenOpened && looking.compareAndSet(false, true)) {
                Thread.ofVirtual().start { try { lookUp() } finally { looking.set(false) } }
            }
            return TownStreetsDto(StreetsStatus.LOOKING, town.name)
        }
        val work = work(userId, town, plan, runs, zone, today)
        // Those who haven't been here since are worked out when they are.
        answers.values.removeIf { it.today < today.minusDays(1) }
        answers[userId] = Answer(state, today, work.dto, usualStart(mostlyAt(runs)), town.id, plan, work)
        return work.dto
    }

    /** The streets of someone's town, once they are here. */
    class Town(val id: String, val name: String, val lat: Double, val lng: Double, val streets: List<Street>, val map: StreetMap)

    fun playground(userId: UUID): Town? {
        if (alone(userId).status != StreetsStatus.READY) return null
        val a = answers[userId] ?: return null
        val city = cities.find(a.town) ?: return null
        return Town(city.id, city.name, city.lat, city.lng, a.plan.streets, a.work.map)
    }

    /** Loops of about [meters] from where they usually start, along streets not run yet. */
    fun routes(userId: UUID, meters: Int): StreetRoutesDto {
        if (meters !in StreetRoutesDto.MIN_METERS..StreetRoutesDto.MAX_METERS) {
            throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "A route is ${StreetRoutesDto.MIN_METERS} to ${StreetRoutesDto.MAX_METERS} metres long")
        }
        if (of(userId).status != StreetsStatus.READY) return StreetRoutesDto()
        val a = answers[userId] ?: return StreetRoutesDto()
        return StreetRoutesDto(a.finder.loops(a.start, meters.toDouble()).map { StreetRouteDto(it.meters.roundToInt(), it.newMeters.roundToInt(), ActivityMetrics.encodePolyline(it.points)) })
    }

    /** From where they usually start through an area, along what isn't theirs there, or could be lost. */
    fun routeTo(userId: UUID, area: String): StreetRoutesDto {
        if (alone(userId).status != StreetsStatus.READY) return StreetRoutesDto()
        val a = answers[userId] ?: return StreetRoutesDto()
        val place = a.plan.areas.find(area) ?: return StreetRoutesDto()
        val owner = if (repo.shares(userId)) standing(userId, a).owner else a.work.ago.mapValues { userId }
        val risky = of(userId).territory?.areas?.firstOrNull { it.id == area }?.streets.orEmpty().filter { it.atRisk }.mapTo(HashSet()) { it.name }
        val wanted = place.pieces.filterTo(HashSet()) { owner[it] != userId || a.plan.streets[a.work.map.street(it)].name in risky }
        val finder = RouteFinder(a.plan.streets) { street, meters -> a.plan.map.pieceAt(street, meters) in wanted }
        val r = finder.through(a.start) ?: return StreetRoutesDto()
        return StreetRoutesDto(listOf(StreetRouteDto(r.meters.roundToInt(), r.newMeters.roundToInt(), ActivityMetrics.encodePolyline(r.points))))
    }

    private fun zone(userId: UUID): ZoneId = try {
        profiles.find(userId)?.timezone?.let(ZoneId::of)
    } catch (_: DateTimeException) {
        null
    } ?: ZoneOffset.UTC

    /** The middle of where the latest runs started. */
    private fun usualStart(runs: List<StreetRun>): Pair<Double, Double> =
        runs.takeLast(LATEST).let { r -> r.map { it.lat }.sorted()[r.size / 2] to r.map { it.lng }.sorted()[r.size / 2] }

    private val plans = ConcurrentHashMap<String, Plan>()

    private fun plan(cityId: String): Plan? {
        val since = repo.since(cityId) ?: return null
        return plans.compute(cityId) { _, old -> old?.takeIf { it.since == since } ?: repo.streets(cityId)?.let { Plan(since, it) } }
    }

    private fun mostlyAt(runs: List<StreetRun>): List<StreetRun> = runs.groupBy { (it.lat * 10).roundToInt() to (it.lng * 10).roundToInt() }.values.maxBy { it.size }

    /** The town where most of their runs start; null without a run outside. */
    fun townOf(userId: UUID): City? = repo.runs(userId).takeIf { it.isNotEmpty() }?.let(::town)

    /** The town nearest to where most runs start. */
    private fun town(runs: List<StreetRun>): City {
        val most = mostlyAt(runs)
        return cities.nearest(most.map { it.lat }.average(), most.map { it.lng }.average())
    }

    /** What each of these runs did in town: read from its recording the first time only. */
    private fun passed(runs: List<StreetRun>, cityId: String, plan: Plan): Map<UUID, RunStreets> {
        val known = repo.passed(runs.map { it.id }, cityId, plan.since)
        return runs.associate { run -> run.id to (known[run.id] ?: look(run.id, plan.map).also { repo.savePassed(run.id, cityId, plan.since, it) }) }
    }

    private fun look(run: UUID, map: StreetMap): RunStreets {
        val nothing = RunStreets(emptySet(), emptyList())
        val gps = activities.streams(run, setOf(StreamMetric.LAT, StreamMetric.LNG)).associateBy { it.metric }
        val lat = gps[StreamMetric.LAT]?.values ?: return nothing
        val lng = gps[StreamMetric.LNG]?.values ?: return nothing
        val valid = lat.indices.filter { lat[it].isFinite() && lng[it].isFinite() }
        return RunStreets(map.along(lat, lng), setOfNotNull(valid.firstOrNull(), valid.lastOrNull()).map { lat[it] to lng[it] })
    }

    private fun work(userId: UUID, town: City, plan: Plan, runs: List<StreetRun>, zone: ZoneId, today: LocalDate): Work {
        val map = plan.map
        val streets = plan.streets
        val whole = HashMap<String, Double>()
        map.metersByStreet().forEachIndexed { i, m -> streets[i].name?.let { whole.merge(it, m, Double::plus) } }
        val done = HashMap<String, Double>()
        fun finished() = whole.count { (name, m) -> (done[name] ?: 0.0) >= m * MOST }
        val ran = HashSet<Int>()
        val firsts = mutableListOf<StreetRunDto>()
        // How long ago each piece was run, in days, for those that count.
        val ago = HashMap<Int, MutableSet<Int>>()
        val hidden = HashSet<Int>()
        val lately = mutableListOf<Passage>()
        val passed = passed(runs, town.id, plan)
        for (run in runs) {
            val along = passed.getValue(run.id).pieces
            val days = ChronoUnit.DAYS.between(LocalDate.ofInstant(run.startAt.toJavaInstant(), zone), today).toInt().coerceAtLeast(0)
            // Some longer than a street is kept: what the runs of the last days changed depends on them.
            if (days < TerritoryDto.DAYS + TerritoryNewsDto.DAYS && run.onFoot) {
                val ends = passed.getValue(run.id).ends.flatMapTo(HashSet()) { (lat, lng) -> Doorstep.around(userId, lat, lng).let { (la, ln) -> map.around(la, ln, Doorstep.HIDDEN_M) } }
                lately += Passage(run.id, run.startAt, days, along, ends)
                if (days < TerritoryDto.DAYS) {
                    along.forEach { ago.getOrPut(it) { HashSet() } += days }
                    hidden += ends
                }
            }
            val new = along - ran
            ran += new
            val before = finished()
            for (piece in new) streets[map.street(piece)].name?.let { done.merge(it, map.length(piece), Double::plus) }
            val meters = map.meters { it in new }
            if (meters >= WORTH_SAYING_M) firsts += finished().let { StreetRunDto(run.id.toString(), run.startAt, meters, it - before, map.meters { piece -> piece in ran }, it) }
        }
        val dto = TownStreetsDto(
            StreetsStatus.READY, town.name, totalM = map.meters(), ranM = map.meters { it in ran }, streets = whole.size, streetsRan = finished(),
            ran = map.lines { it in ran }.map(ActivityMetrics::encodePolyline), left = map.lines { it !in ran }.map(ActivityMetrics::encodePolyline),
            runs = firsts.asReversed(), territory = territory(streets, map, whole, ago),
        )
        return Work(dto, ran, map, whole, ago, hidden, lately)
    }

    /** The streets most of which is held, and for how much longer. */
    private fun kept(streets: List<Street>, map: StreetMap, whole: Map<String, Double>, ago: Map<Int, Set<Int>>): List<FadingStreetDto> {
        val byName = ago.keys.filter { streets[map.street(it)].name != null }.groupBy { streets[map.street(it)].name!! }
        // A street goes when too little of it is left: with the piece that takes it below [MOST], oldest first.
        return byName.mapNotNull { (name, pieces) ->
            var kept = 0.0
            pieces.map { ago.getValue(it).min() to map.length(it) }.sortedBy { it.first }
                .firstOrNull { (_, m) -> kept += m; kept >= whole.getValue(name) * MOST }
                ?.let { (days, _) -> FadingStreetDto(name, TerritoryDto.DAYS - 1 - days) }
        }
    }

    private fun territory(streets: List<Street>, map: StreetMap, whole: Map<String, Double>, ago: Map<Int, Set<Int>>): TerritoryDto {
        val left = kept(streets, map, whole, ago)
        return TerritoryDto(
            heldM = map.meters { it in ago }, streets = left.size,
            held = map.lines { it in ago }.map(ActivityMetrics::encodePolyline),
            often = map.lines { (ago[it]?.size ?: 0) >= TerritoryDto.OFTEN }.map(ActivityMetrics::encodePolyline),
            fading = left.filter { it.daysLeft < TerritoryDto.SOON }.sortedWith(compareBy({ it.daysLeft }, { it.name })),
        )
    }

    /** Looks up the towns someone is waiting for; after a failure, opening the page asks again only once a
     * while has passed: two minutes at first, then longer and longer. */
    fun lookUp(now: Instant = now()) {
        for ((id, attempts) in repo.due(now)) {
            val city = cities.find(id) ?: continue
            try {
                val streets = source.around(city)
                repo.save(id, streets, now)
                log.info("Streets of a town are here: {}", streets.size)
            } catch (e: StreetsUnavailable) {
                repo.failed(id, now + (2 shl attempts.coerceAtMost(10)).minutes.coerceAtMost(MAX_WAIT))
                log.warn("No streets could be looked up: {} ({})", e.message, generateSequence(e.cause) { it.cause }.lastOrNull()?.toString()?.take(200))
            }
        }
    }

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** Less is a corner, not a new street. */
        const val WORTH_SAYING_M = 50
        const val LATEST = 20
        const val AREA_STREETS = 12

        /** Most days, then the latest, then always the same one, so that everyone is told the same. */
        val FIRST = compareByDescending<Pair<UUID, Set<Int>>> { it.second.size }.thenBy { it.second.min() }.thenBy { it.first }

        /** How much of a street makes it run: its ends are often cut short. */
        const val MOST = 0.75
        val MAX_WAIT = (24 * 60).minutes
    }
}

@RestController
class StreetsController(private val streets: StreetsService) {
    @GetMapping(ApiPaths.STREETS)
    fun all(@AuthenticationPrincipal jwt: Jwt): TownStreetsDto = streets.of(jwt.userId())

    @PutMapping(ApiPaths.STREETS_SHARING)
    fun share(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: StreetSharingRequest): TownStreetsDto = streets.share(jwt.userId(), request.sharing)

    @GetMapping(ApiPaths.STREET_ROUTES)
    fun routes(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "0") meters: Int, @RequestParam(required = false) area: String?): StreetRoutesDto =
        if (area != null) streets.routeTo(jwt.userId(), area) else streets.routes(jwt.userId(), meters)
}
