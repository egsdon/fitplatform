package io.fitplatform.backend.account

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.ActivityService
import io.fitplatform.backend.coach.proposal.CoachRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.gym.GymRepository
import io.fitplatform.backend.health.PhoneHealthRepository
import io.fitplatform.backend.identity.AuthService
import io.fitplatform.backend.identity.UserRepository
import io.fitplatform.backend.integration.IntegrationRepository
import io.fitplatform.backend.integration.garmin.GarminConnectionService
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.integration.garmin.GarminSyncRepository
import io.fitplatform.backend.journey.JourneyRepository
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.progress.GarminPredictionRepository
import io.fitplatform.backend.push.PushDeviceRepository
import io.fitplatform.backend.safety.Decent
import io.fitplatform.backend.shoe.ShoeRepository
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.backend.streets.StreetsRepository
import io.fitplatform.backend.training.PlanLetterRepository
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.PlanService
import io.fitplatform.backend.training.advice.PlanAdviceRepository
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountDto
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.account.AgreeRequest
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.fitplatform.contracts.api.account.ExportedAccountDto
import io.fitplatform.contracts.api.account.ExportedActivityDto
import io.fitplatform.contracts.api.account.ExportedActivityFilesDto
import io.fitplatform.contracts.api.account.ExportedFitnessDto
import io.fitplatform.contracts.api.account.ExportedHealthDayDto
import io.fitplatform.contracts.api.account.ExportedHrZonesDto
import io.fitplatform.contracts.api.account.ExportedModelCallDto
import io.fitplatform.contracts.api.account.ExportedSocialDto
import io.fitplatform.contracts.api.account.ExportedVo2maxDto
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.contracts.api.account.UpdateAccountRequest
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.garminAttribution
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.validation.Validation
import jakarta.servlet.http.HttpServletResponse
import java.io.OutputStream
import java.time.Clock
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

class AccountRow(val id: UUID, val email: String, val passwordHash: String, val createdAt: Instant, val phone: String?, val photoKey: String?, val termsVersion: Int, val username: String?)

/** An activity in the export: its files are named by date and id, never by the uploaded name. */
class ActivityFile(val id: UUID, val startAt: Instant, val name: String, val fileKey: String?, val originalFileName: String?)

@Repository
class AccountRepository(private val jdbc: JdbcClient) {
    fun find(userId: UUID): AccountRow? =
        jdbc.sql("select id, email, password_hash, created_at, phone, photo_key, terms_version, username from user_account where id = :u")
            .param("u", userId)
            .query { rs, _ -> AccountRow(rs.uuid("id"), rs.getString("email"), rs.getString("password_hash"), rs.instant("created_at"), rs.getString("phone"), rs.getString("photo_key"), rs.getInt("terms_version"), rs.getString("username")) }
            .optional().orElse(null)

    /** False when the picture is not [before] any more, or the account is gone. */
    fun savePhotoKey(userId: UUID, before: String?, key: String?): Boolean =
        jdbc.sql("update user_account set photo_key = :key where id = :u and photo_key is not distinct from cast(:before as text)")
            .param("key", key).param("before", before).param("u", userId).update() == 1

    /** A null [username] stays as it is. */
    fun save(userId: UUID, phone: String?, username: String?, now: Instant) {
        jdbc.sql("update user_account set phone = :p, username = coalesce(cast(:n as text), username), updated_at = :now where id = :u")
            .param("p", phone).param("n", username).param("now", now.toOffsetDateTime()).param("u", userId).update()
    }

    fun agree(userId: UUID, version: Int, now: Instant) {
        jdbc.sql("update user_account set terms_version = :v, terms_at = :now where id = :u and terms_version < :v").param("v", version).param("now", now.toOffsetDateTime()).param("u", userId).update()
    }

    /** What someone did with others: their own words and choices, not theirs. */
    fun social(userId: UUID): ExportedSocialDto {
        fun list(sql: String) = jdbc.sql(sql).param("u", userId).query(String::class.java).list().filterNotNull()
        return ExportedSocialDto(
            friends = list("select p.display_name from friendship f join user_profile p on p.user_id = f.friend_id where f.user_id = :u order by f.since"),
            crew = list("select c.name from crew c join crew_member m on m.crew_id = c.id where m.user_id = :u").firstOrNull(),
            comments = list("select text from run_comment where user_id = :u order by at"),
            blocked = list("select p.display_name from user_block b join user_profile p on p.user_id = b.blocked_id where b.user_id = :u order by b.at"),
            segments = list("select coalesce(street, 'A stretch of road') || ', ' || meters || ' m' from segment where user_id = :u order by n"),
            bets = list("select meters || ' m by ' || until || ' against ' || p.display_name from bet b join user_profile p on p.user_id = case when b.user_id = :u then b.friend_id else b.user_id end where :u in (b.user_id, b.friend_id) order by asked_at"),
            treasuresFound = list("select monday::text from treasure_find where user_id = :u order by monday"),
            plus = list("select store || ' until ' || until from plus where user_id = :u union all select 'a present until ' || until from plus_gift where user_id = :u").joinToString(", ").ifEmpty { null },
            birthdayWishes = list("select p.display_name || ', ' || w.day from birthday_wish w join user_profile p on p.user_id = w.user_id where w.from_id = :u order by w.day"),
            follows = list("select p.display_name || case when f.accepted then '' else ', asked' end from follow f join user_profile p on p.user_id = f.followed_id where f.user_id = :u order by f.since"),
            followers = list("select p.display_name || case when f.accepted then '' else ', asks' end from follow f join user_profile p on p.user_id = f.user_id where f.followed_id = :u order by f.since"),
            followedBy = list("select follow_rule from user_profile where user_id = :u").firstOrNull(),
            runsSeenBy = list("select runs_for from user_profile where user_id = :u").firstOrNull(),
            findable = list("select user_id::text from user_profile where user_id = :u and findable").isNotEmpty(),
            photoShown = list("select user_id::text from user_profile where user_id = :u and photo_shown").isNotEmpty(),
            seasonAwards = list("select season || ', ' || kind || ', ' || value from season_award where user_id = :u order by season, kind"),
            safetyLink = list("select coalesce('run of ' || started_at || coalesce(', at ' || lat || ' ' || lng, ''), 'no run') from safety_link where user_id = :u").firstOrNull(),
            crashes = list("select at || ', ' || app_version || ', ' || error from crash_report where user_id = :u order by at"),
        )
    }

    fun activities(userId: UUID): List<ActivityFile> =
        jdbc.sql(
            """
            select id, start_at, name, fit_file_key, original_file_name from activity
            where user_id = :u and deleted_at is null order by start_at, id
            """,
        ).param("u", userId)
            .query { rs, _ ->
                ActivityFile(rs.uuid("id"), rs.instant("start_at"), rs.getString("name"), rs.getString("fit_file_key"), rs.getString("original_file_name"))
            }.list()

    fun modelCalls(userId: UUID): List<ExportedModelCallDto> =
        jdbc.sql("select * from coach_model_call where user_id = :u order by created_at, attempt")
            .param("u", userId)
            .query { rs, _ ->
                val request = rs.getString("request")
                ExportedModelCallDto(
                    createdAt = rs.instant("created_at"),
                    purpose = rs.getString("purpose"),
                    model = rs.getString("model"),
                    promptVersion = rs.getString("prompt_version"),
                    attempt = rs.getInt("attempt"),
                    outcome = rs.getString("outcome"),
                    request = runCatching { Json.parseToJsonElement(request) }.getOrElse { JsonPrimitive(request) },
                    response = rs.getString("response"),
                )
            }.list()

    /**
     * Deletes the account; every table cascades from it. Returns the stored files' keys, tombstoned activities' too,
     * for the caller to remove once this commits. The account row is locked first: an import still running holds a
     * key-share lock on it, so this waits for it and its file is in the list; one that starts later fails on the
     * missing account and removes its own file.
     */
    @Transactional
    fun delete(userId: UUID): List<String>? {
        val found = jdbc.sql("select id from user_account where id = :u for update").param("u", userId).query(UUID::class.java).optional()
        if (found.isEmpty) return null
        val keys = jdbc.sql("select fit_file_key from activity where user_id = :u and fit_file_key is not null")
            .param("u", userId).query(String::class.java).list().filterNotNull()
        val photos = jdbc.sql("select unnest(photos) from activity where user_id = :u").param("u", userId).query(UUID::class.java).list()
            .filterNotNull().map { ActivityRepository.photoKey(userId, it) }
        val photo = jdbc.sql("select photo_key from user_account where id = :u and photo_key is not null")
            .param("u", userId).query(String::class.java).list().filterNotNull()
        jdbc.sql("delete from user_account where id = :u").param("u", userId).update()
        return keys + photos + photo
    }
}

@Service
class AccountService(
    private val accounts: AccountRepository,
    private val profiles: ProfileRepository,
    private val activities: ActivityRepository,
    private val activityService: ActivityService,
    private val plans: PlanRepository,
    private val planService: PlanService,
    private val coach: CoachRepository,
    private val planAdvice: PlanAdviceRepository,
    private val integrations: IntegrationRepository,
    private val garmin: GarminConnectionService,
    private val garminSync: GarminSyncRepository,
    private val garminPredictions: GarminPredictionRepository,
    private val garminHealth: GarminHealthRepository,
    private val phoneHealth: PhoneHealthRepository,
    private val shoes: ShoeRepository,
    private val streets: StreetsRepository,
    private val gym: GymRepository,
    private val journeys: JourneyRepository,
    private val letters: PlanLetterRepository,
    private val pushDevices: PushDeviceRepository,
    private val blobs: BlobStore,
    private val auth: AuthService,
    private val users: UserRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun get(userId: UUID): AccountDto = requireAccount(userId).let { AccountDto(it.email, it.phone, it.createdAt, it.termsVersion, it.username) }

    fun update(userId: UUID, req: UpdateAccountRequest): AccountDto {
        requireAccount(userId)
        val phone = req.phone?.trim()?.ifEmpty { null }
        phone?.let(Validation::phone)?.takeIf { it.isNotEmpty() }?.let { throw ApiException.validation(it) }
        val username = req.username?.let(Validation::normalizeUsername)
        if (username != null) {
            Validation.username(username).takeIf { it.isNotEmpty() }?.let { throw ApiException.validation(it) }
            Decent.check(username, "username")
            if (users.usernameTaken(username, but = userId)) throw UserRepository.usernameTaken()
        }
        try {
            accounts.save(userId, phone, username, clock.instant().toKotlinInstant())
        } catch (_: DuplicateKeyException) {
            throw UserRepository.usernameTaken() // someone took it just now
        }
        return get(userId)
    }

    fun agree(userId: UUID, version: Int): AccountDto {
        if (version !in 1..Terms.VERSION) throw ApiException.validation(listOf(FieldError("version", "UNKNOWN", "There is no such version")))
        accounts.agree(userId, version, clock.instant().toKotlinInstant())
        return get(userId)
    }

    /** Deletes the account and all its data if [password] is the account's. Stored files go after the rows. */
    fun delete(userId: UUID, password: String) {
        val account = accounts.find(userId) ?: throw notFound()
        auth.askPassword(userId, password, account.passwordHash)
        remove(userId)
    }

    /** Deletes the account and all its data. Whoever calls this has made sure that it is meant. */
    fun remove(userId: UUID) {
        val keys = accounts.delete(userId) ?: throw notFound()
        var failed = 0
        keys.forEach { key ->
            try {
                blobs.delete(key)
            } catch (e: Exception) {
                failed++
                log.warn("Could not delete stored file {} of a deleted account", key, e)
            }
        }
        log.info("Deleted an account: {} stored files removed, {} left to clean up", keys.size - failed, failed)
    }

    /** Checks the account exists, so a missing one gets a problem response before the ZIP starts. */
    fun requireAccount(userId: UUID): AccountRow = accounts.find(userId) ?: throw notFound()

    /** Writes the export ZIP to [out]: account.json, a README, and each activity's data and original file. */
    fun export(account: AccountRow, out: OutputStream) {
        val userId = account.id
        val now = clock.instant().toKotlinInstant()
        val list = accounts.activities(userId)
        ZipOutputStream(out).use { zip ->
            fun put(path: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
            put(AccountExportDto.README_FILE, README.toByteArray())
            val photo = account.photoKey?.let(blobs::get)
            photo?.let { put(AccountExportDto.PHOTO_FILE, it) }

            val files = list.map { a ->
                val base = "${AccountExportDto.ACTIVITIES_FOLDER}/${a.startAt.toString().take(10)}_${a.id}"
                val detail = activityService.detail(userId, a.id)
                val stored = activities.streams(a.id, StreamMetric.entries.toSet())
                val data = ExportedActivityDto(
                    attribution = detail.summary.garminAttribution,
                    activity = detail,
                    cadenceUnit = if (stored.any { it.metric == StreamMetric.CADENCE }) ActivityRepository.cadenceUnitFor(detail.summary.sport) else null,
                    streams = stored.sortedBy { it.metric.ordinal }
                        .associate { s -> s.metric to s.values.map { v -> v.takeUnless(Double::isNaN) } },
                )
                put("$base.json", ContractsJson.encodeToString(ExportedActivityDto.serializer(), data).toByteArray())
                val original = a.fileKey?.let { key ->
                    blobs.get(key)?.let { bytes ->
                        val extension = a.originalFileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: "fit"
                        "$base.$extension".also { put(it, bytes) }
                    }
                }
                detail.summary.photos.forEachIndexed { i, photo ->
                    blobs.get(ActivityRepository.photoKey(userId, UUID.fromString(photo)))?.let { put("${base}_photo${i + 1}.jpg", it) }
                }
                ExportedActivityFilesDto(a.id.toString(), a.startAt, a.name, "$base.json", original, a.originalFileName)
            }

            val farFuture = LocalDate(9999, 12, 31)
            val document = AccountExportDto(
                exportedAt = now,
                account = ExportedAccountDto(userId.toString(), account.email, account.createdAt, account.phone, AccountExportDto.PHOTO_FILE.takeIf { photo != null }, account.username),
                profile = profiles.find(userId),
                records = activityService.records(userId),
                plans = plans.listPlans(userId).map { planService.get(userId, it.id) },
                workouts = plans.workoutsBetween(userId, LocalDate(1900, 1, 1), farFuture).filter { it.planId == null },
                coachProposals = coach.listProposals(userId, Int.MAX_VALUE),
                planBreaks = planAdvice.allBreaks(userId),
                coachModelCalls = accounts.modelCalls(userId),
                activities = files,
                integrations = integrations.findAll(userId).map { garmin.status(userId) },
                pushDevices = pushDevices.export(userId),
                garminVo2max = garminSync.vo2max(userId, java.time.LocalDate.of(1900, 1, 1), farFuture.toJavaLocalDate())
                    .map { ExportedVo2maxDto(it.day.toKotlinLocalDate(), it.value, it.precise) },
                garminPredictions = garminPredictions.all(userId),
                shoes = shoes.all(userId),
                gym = gym.all(userId),
                garminHealth = garminHealth.days(userId, java.time.LocalDate.of(1900, 1, 1), farFuture.toJavaLocalDate()).map {
                    ExportedHealthDayDto(
                        it.day.toKotlinLocalDate(), it.sleepSeconds, it.deepSeconds, it.lightSeconds, it.remSeconds, it.awakeSeconds, it.sleepScore,
                        it.hrvNight, it.hrvWeek, it.hrvStatus, it.hrvBalancedLow, it.hrvBalancedHigh, it.restingHr,
                        it.bodyBatteryHigh, it.bodyBatteryLow, it.bodyBatteryLatest, it.weightKg, it.steps, it.stepGoal, it.stressAvg,
                        it.intensityModerate, it.intensityVigorous, it.intensityGoal,
                    )
                },
                phoneHealth = phoneHealth.days(userId, java.time.LocalDate.of(1900, 1, 1), farFuture.toJavaLocalDate()),
                garminFitness = garminHealth.fitness(userId)?.let { ExportedFitnessDto(it.fitnessAge, it.age, it.weekStartsOn?.name) },
                journeys = journeys.all(userId),
                letters = letters.all(userId).mapKeys { it.key.toString() },
                sharesStreets = streets.shares(userId),
                social = accounts.social(userId),
                garminHrZones = garminHealth.zones(userId)?.let { ExportedHrZonesDto(it.sport, it.method, it.maxHr, it.restingHr, it.thresholdHr, it.floors) },
            )
            put(AccountExportDto.ACCOUNT_FILE, ContractsJson.encodeToString(AccountExportDto.serializer(), document).toByteArray())
        }
    }

    private fun notFound() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Account not found")

    private companion object {
        val README = """
            Your Streethold data
            =====================

            account.json   Your account, profile, records, plans (with their weeks and workouts), workouts you
                           added yourself, breaks you took, the coach's proposals, every request to the coach's language
                           model (what it was sent about you and what it answered), your connections to
                           other services, such as Garmin, the VO2max Garmin sent, Garmin's predicted
                           race times as you set them, and Garmin's sleep, HRV, resting heart rate, Body
                           Battery, weight and heart rate zones; the cities you ran to, and your letters
                           to race day, with their words even before they open; your friends' names, your
                           comments, bets, segments, treasures and your Plus subscription.
            photo.jpg      Your profile picture, if you have one.
            activities/    For each activity: <date>_<id>.json, the activity as its page shows it (summary,
                           laps, splits, best efforts, your note) and every recorded sample; your photos of it;
                           and, if you imported a file, that file exactly as you uploaded it.

            Values are as stored. Where the app says whether a value was measured by your device, calculated
            by the app, or entered by you, the files say so too ("source"). Nothing is filled in.

            Activities recorded on a Garmin device, or sent by Garmin, say so in "attribution" (for example
            "Garmin Forerunner 965"). If you share them, keep that with them: Garmin asks that its data stay credited.

            Not included: your password (only a one-way hash of it is stored), sign-in tokens (ours, and
            those of services you connected), and records the server keeps to avoid doing a request twice.

            The files are JSON. Times are UTC (ISO 8601). Distances are in meters, durations in seconds and
            speeds in meters per second, unless a field's name says otherwise.
        """.trimIndent() + "\n"
    }
}

@RestController
class AccountController(private val accounts: AccountService, private val auth: AuthService) {
    @GetMapping(ApiPaths.ME_ACCOUNT)
    fun get(@AuthenticationPrincipal jwt: Jwt): AccountDto = accounts.get(jwt.userId())

    @PutMapping(ApiPaths.ME_ACCOUNT)
    fun update(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: UpdateAccountRequest): AccountDto = accounts.update(jwt.userId(), req)

    @PutMapping(ApiPaths.ME_TERMS)
    fun agree(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: AgreeRequest): AccountDto = accounts.agree(jwt.userId(), req.version)

    /** Changes the password and signs the other devices out. */
    @PostMapping(ApiPaths.ME_PASSWORD)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun changePassword(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: ChangePasswordRequest) = auth.changePassword(jwt.userId(), req)

    /** A ZIP of everything stored about you. */
    @GetMapping(ApiPaths.ME_EXPORT)
    fun export(@AuthenticationPrincipal jwt: Jwt, response: HttpServletResponse) {
        val account = accounts.requireAccount(jwt.userId())
        response.contentType = AccountExportDto.MEDIA_TYPE
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"${exportFileName()}\"")
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store")
        accounts.export(account, response.outputStream)
    }

    /** Deletes your account and everything in it. */
    @PostMapping(ApiPaths.ME_DELETE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: DeleteAccountRequest) {
        accounts.delete(jwt.userId(), req.password)
    }

    private fun exportFileName() = "streethold-export-${java.time.LocalDate.now(java.time.ZoneOffset.UTC)}.zip"
}
