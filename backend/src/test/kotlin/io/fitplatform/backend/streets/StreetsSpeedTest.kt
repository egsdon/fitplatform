package io.fitplatform.backend.streets

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.activity.StreamCodec
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.streets.TownStreetsDto
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

/** How long the streets answer takes in a pretend town. Only when asked for: SPEED=1 ./gradlew :backend:test --tests "*StreetsSpeedTest" -i */
@EnabledIfEnvironmentVariable(named = "SPEED", matches = "1")
class StreetsSpeedTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var repo: StreetsRepository
    @Autowired private lateinit var activities: ActivityRepository
    @Autowired private lateinit var cities: Cities
    @Autowired private lateinit var source: StreetSource
    @Autowired private lateinit var props: StreetsProperties
    @Autowired private lateinit var profiles: ProfileRepository
    @Autowired private lateinit var blocks: Blocks
    @Autowired private lateinit var plus: PlusService

    private fun at(c: Pair<Double, Double>, x: Double, y: Double) = c.first + y / 111_320 to c.second + x / (111_320 * cos(c.first * PI / 180))

    /** A grid of 120 m, 10 km wide, each name 840 m long. */
    private fun grid(c: Pair<Double, Double>): List<Street> = (-41..41).flatMap { row ->
        (-6..5).flatMap { part ->
            val along = (0..7).map { (part * 7 + it) * 120.0 }
            listOf(Street("East $row $part", along.map { at(c, it, row * 120.0) }), Street("North $row $part", along.map { at(c, row * 120.0, it) }))
        }
    }

    /** 6 to 9 km round some blocks, a point a second, up to 4 m beside the street: GPS strays slowly. */
    private fun track(c: Pair<Double, Double>, random: Random): List<Pair<Double, Double>> {
        val (x0, y0) = random.nextInt(-20, 8) * 120.0 to random.nextInt(-20, 8) * 120.0
        val (w, h) = random.nextInt(10, 20) * 120.0 to random.nextInt(14, 19) * 120.0
        val round = 2 * (w + h)
        val drift = random.nextDouble(100.0)
        return (0..(round / 3.2).toInt()).map { i ->
            val m = i * 3.2
            val (x, y) = when { m < w -> m to 0.0; m < w + h -> w to m - w; m < 2 * w + h -> 2 * w + h - m to h; else -> 0.0 to round - m }
            at(c, x0 + x + 4 * sin(drift + i / 40.0), y0 + y + 4 * cos(drift + i / 55.0))
        }
    }

    private fun clone(template: UUID, n: Int, c: Pair<Double, Double>, runs: Int, random: Random): List<UUID> {
        val run = jdbc.sql("select id from activity where user_id = :u").param("u", template).query { rs, _ -> rs.uuid("id") }.single()
        val tracks = List(30) { track(c, random).let { t -> Triple(t, StreamCodec.encode(DoubleArray(t.size) { i -> t[i].first }, 1e7), StreamCodec.encode(DoubleArray(t.size) { i -> t[i].second }, 1e7)) } }
        return List(n) {
            val u = UUID(random.nextLong(), random.nextLong())
            jdbc.sql("insert into user_account select (jsonb_populate_record(t, jsonb_build_object('id', cast(:n as text), 'email', cast(:e as text)))).* from user_account t where id = :t").param("n", u.toString()).param("e", uniqueEmail()).param("t", template).update()
            jdbc.sql("insert into user_profile select (jsonb_populate_record(t, jsonb_build_object('user_id', cast(:n as text), 'share_streets', true, 'display_name', cast(:name as text)))).* from user_profile t where user_id = :t").param("n", u.toString()).param("name", "Runner $it").param("t", template).update()
            jdbc.sql("insert into runner_town (user_id, changed) values (:u, nextval('sync_seq'))").param("u", u).update()
            repeat(runs) { r ->
                val id = UUID(random.nextLong(), random.nextLong())
                val (t, lat, lng) = tracks[random.nextInt(tracks.size)]
                val start = kotlin.time.Clock.System.now() - (if (r % 2 == 0) random.nextInt(0, 36) else random.nextInt(40, 700)).days - (r + 5).minutes
                jdbc.sql("insert into activity select (jsonb_populate_record(t, jsonb_build_object('id', cast(:n as text), 'user_id', cast(:u as text), 'start_at', cast(:at as timestamptz), 'fit_sha256', null, 'external_id', null, 'start_lat', cast(:la as double precision), 'start_lng', cast(:ln as double precision), 'change_seq', nextval('sync_seq')))).* from activity t where id = :t")
                    .param("n", id.toString()).param("u", u.toString()).param("at", start.toOffsetDateTime()).param("la", t[0].first).param("ln", t[0].second).param("t", run).update()
                for ((m, data) in listOf(StreamMetric.LAT to lat, StreamMetric.LNG to lng)) {
                    jdbc.sql("insert into activity_stream (activity_id, metric, encoding, scale, sample_count, data) values (:a, :m, :e, 1e7, :n, :d)").param("a", id).param("m", m.name).param("e", StreamCodec.ENCODING).param("n", t.size).param("d", data).update()
                }
            }
            u
        }
    }

    private fun service(clock: Clock) = StreetsService(repo, activities, cities, source, props, clock, profiles, blocks, plus)

    @Test
    fun speed() {
        jdbc.sql("delete from town_streets").update()
        jdbc.sql("update user_profile set share_streets = false").update()
        val token = register().accessToken
        importFit(token, FitFixtures.activity())
        val me = jdbc.sql("select user_id from activity order by change_seq desc limit 1").query { rs, _ -> rs.uuid("user_id") }.single()
        val (here, there) = (44.8125 to 20.4612) to (48.2085 to 16.3721)
        for (c in listOf(here, there)) cities.nearest(c.first, c.second).let { city ->
            repo.want(city.id, kotlin.time.Clock.System.now())
            repo.save(city.id, grid(c), kotlin.time.Clock.System.now())
        }
        StreetMap(grid(here).map { it.points }).let { map ->
            repeat(50) { map.around(here.first, here.second, Doorstep.HIDDEN_M) }
            println("SPEED around: %.2f ms each, %d pieces".format(measureTime { repeat(200) { map.around(here.first, here.second, Doorstep.HIDDEN_M) } }.inWholeMicroseconds / 200_000.0, map.all.count()))
        }
        val random = Random(1)
        val town = clone(me, 18, here, 60, random)
        val city = cities.nearest(here.first, here.second).id
        fun ms(block: () -> Unit) = measureTime(block).inWholeMicroseconds / 1000.0
        fun measure(name: String) {
            var day = 0L
            val clock = object : Clock() {
                override fun getZone() = ZoneOffset.UTC
                override fun withZone(zone: ZoneId) = this
                override fun instant() = systemUTC().instant().plus(Duration.ofDays(day))
            }
            val s = service(clock)
            val here = s.players(city).map { it.id }.filter { it in town }
            val restart = ms { s.of(here[0]) }
            val next = List(15) { ms { s.of(here[0]) } }.sorted()[7]
            val mate = ms { s.of(here[1]) }
            // As when a run comes: one recording to read, and the town to work out.
            jdbc.sql("delete from run_streets where activity_id = (select id from activity where user_id = :u order by start_at desc limit 1)").param("u", here[2]).update()
            jdbc.sql("update runner_town set city_id = null, changed = nextval('sync_seq') where user_id = :u").param("u", here[2]).update()
            val changed = ms { s.of(here[0]) }
            day = 1
            val tomorrow = ms { s.of(here[0]) }
            val dto = s.of(here[0])
            var json = ""
            val write = List(5) { ms { json = ContractsJson.encodeToString(TownStreetsDto.serializer(), dto) } }.sorted()[2]
            day = 25 // for streets to be about to go
            val (most, loose) = here.map { it to s.of(it).territory!!.loose.size }.maxBy { it.second }
            val loop = ms { s.routes(most, 8_000, loose = true) }
            val again = ms { s.routes(most, 8_000, loose = true) }
            println("SPEED loop past %d loose streets: %.0f ms, again %.0f ms".format(loose, loop, again))
            println("SPEED $name (%d): after a restart %.0f ms, next %.0f ms, another player %.0f ms, after a run %.0f ms, a new day %.0f ms; %d KB, written in %.0f ms; %d m held, %d m by others".format(here.size, restart, next, mate, changed, tomorrow, json.length / 1024, write, dto.territory!!.heldM, dto.territory!!.others.sumOf { it.heldM }))
        }
        measure("in town, nothing known")
        println("SPEED kept: " + jdbc.sql("select count(*) || ' with ' || avg(cardinality(pieces)) || ' pieces' from run_streets").query(String::class.java).single())
        measure("in town")
        clone(me, 150, there, 30, random)
        measure("in town, 150 elsewhere, their towns not known")
        measure("in town, 150 elsewhere")
    }
}
