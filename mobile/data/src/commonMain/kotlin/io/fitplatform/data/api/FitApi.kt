package io.fitplatform.data.api

import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.account.AccountDto
import io.fitplatform.contracts.api.account.AgreeRequest
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.account.UpdateAccountRequest
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.ShoesDto
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.BattleAnswerRequest
import io.fitplatform.contracts.api.friends.BattleRequest
import io.fitplatform.contracts.api.friends.CheerRequest
import io.fitplatform.contracts.api.friends.CommentRequest
import io.fitplatform.contracts.api.friends.CrewRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveCheerRequest
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.friends.NewCrewRequest
import io.fitplatform.contracts.api.friends.PeopleDto
import io.fitplatform.contracts.api.friends.PersonDto
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.contracts.api.friends.RelayRequest
import io.fitplatform.contracts.api.friends.ReplaysDto
import io.fitplatform.contracts.api.friends.RivalRequest
import io.fitplatform.contracts.api.friends.RunSharingRequest
import io.fitplatform.contracts.api.friends.SeasonEndDto
import io.fitplatform.contracts.api.friends.WonAwardsDto
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymLogDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.gym.WatchSetsDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.api.health.HealthResultDto
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.ConnectIntervalsRequest
import io.fitplatform.contracts.api.integration.GarminKeyRequest
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.contracts.api.integration.GarminSyncDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.journey.CitiesDto
import io.fitplatform.contracts.api.journey.JourneysDto
import io.fitplatform.contracts.api.journey.NewJourneyRequest
import io.fitplatform.contracts.api.journey.NewLetterRequest
import io.fitplatform.contracts.api.journey.PlanLetterDto
import io.fitplatform.contracts.api.news.NewsDto
import io.fitplatform.contracts.api.plan.AdviceAnswerRequest
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.SetFeelingRequest
import io.fitplatform.contracts.api.plan.SetPlanStrengthRequest
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusGiftRequest
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanListDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRankRequest
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportRequest
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.api.streets.SegmentRequest
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import io.fitplatform.contracts.api.streets.TownPlayDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.contracts.api.sync.SyncChangesDto
import io.fitplatform.contracts.api.weather.WeatherDto
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.domain.ServerClock
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.prepareGet
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.fromHttpToGmtDate
import io.ktor.utils.io.readAvailable
import kotlin.time.Instant
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProviders
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.datetime.LocalDate

/** A non-2xx response, with the server's problem details when it sent them. */
class ApiCallException(val status: Int, val problem: ApiProblem?) :
    RuntimeException("HTTP $status ${problem?.code ?: ""} ${problem?.detail ?: problem?.title ?: ""}")

sealed interface PhotoAnswer {
    data object Same : PhotoAnswer
    data object None : PhotoAnswer
    class New(val tag: String, val jpeg: ByteArray) : PhotoAnswer
}

data class ApiConfig(val baseUrl: String, val logging: Boolean = false, /** The app's own, "0.3.0". */ val version: String = "")

private const val UPLOAD_TIMEOUT_MS = 5 * 60_000L
private const val GARMIN_TIMEOUT_MS = 60_000L

/** Printable ASCII without quotes or backslashes, so the name is safe inside a Content-Disposition header. */
internal fun safeFileName(name: String): String =
    name.substringAfterLast('/').substringAfterLast('\\')
        .map { if (it.code in 32..126 && it != '"' && it != '\\') it else '_' }
        .joinToString("").take(200).ifBlank { "upload" }

/** Hears the server's time from the Date of every answer: see [ServerClock]. */
private val ServerTime = createClientPlugin("ServerTime") {
    onResponse { response ->
        val at = response.headers[HttpHeaders.Date]?.let { runCatching { it.fromHttpToGmtDate() }.getOrNull() }
        if (at != null) ServerClock.heard(Instant.fromEpochMilliseconds(at.timestamp))
    }
}

/** Typed client for the backend's /api/v1. All credentials stay in [SessionManager]. */
class FitApi(engine: HttpClientEngine, config: ApiConfig, private val session: SessionManager) {

    val client: HttpClient = HttpClient(engine) { configure(config) }

    private fun HttpClientConfig<*>.configure(config: ApiConfig) {
        expectSuccess = false
        install(ContentNegotiation) { json(ContractsJson) }
        install(ServerTime)
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
        if (config.logging) {
            install(Logging) { level = LogLevel.INFO } // never BODY/HEADERS: they contain tokens
        }
        defaultRequest {
            url(config.baseUrl)
            contentType(ContentType.Application.Json)
        }
        install(Auth) {
            bearer {
                loadTokens { session.tokens()?.let { BearerTokens(it.accessToken, it.refreshToken) } }
                refreshTokens { refresh(oldTokens?.refreshToken) }
                // Auth endpoints never carry the access token.
                sendWithoutRequest { !it.url.encodedPath.startsWith("${ApiPaths.BASE}/auth/") }
            }
        }
    }

    /**
     * Called by Ktor after a 401. Uses a one-time refresh token; if the server rejects it, the
     * session is over (expired, revoked, or the token family was revoked after a replay).
     */
    private suspend fun io.ktor.client.plugins.auth.providers.RefreshTokensParams.refresh(refreshToken: String?): BearerTokens? {
        val token = refreshToken ?: session.tokens()?.refreshToken ?: return null
        val response = try {
            client.post(ApiPaths.AUTH_REFRESH) {
                markAsRefreshTokenRequest()
                setBody(RefreshRequest(token))
            }
        } catch (e: Exception) {
            return null // offline: keep the session, the original call fails with a network error
        }
        return when {
            response.status.isSuccess() -> {
                val t = response.body<TokenResponse>()
                session.tokensRefreshed(StoredTokens(t.userId, t.accessToken, t.refreshToken))
                BearerTokens(t.accessToken, t.refreshToken)
            }
            response.status == HttpStatusCode.Unauthorized -> {
                session.signedOut()
                null
            }
            else -> null
        }
    }

    /** Forget cached bearer tokens after signing in or out, so the next call reloads them. */
    fun resetAuthCache() {
        client.authProviders.filterIsInstance<BearerAuthProvider>().forEach { it.clearToken() }
    }

    suspend fun register(req: RegisterRequest): TokenResponse =
        client.post(ApiPaths.AUTH_REGISTER) { setBody(req) }.bodyOrThrow()

    suspend fun login(req: LoginRequest): TokenResponse =
        client.post(ApiPaths.AUTH_LOGIN) { setBody(req) }.bodyOrThrow()

    suspend fun forgotPassword(req: ForgotPasswordRequest) {
        client.post(ApiPaths.AUTH_FORGOT_PASSWORD) { setBody(req) }.ensureSuccess()
    }

    suspend fun resetPassword(req: ResetPasswordRequest): TokenResponse =
        client.post(ApiPaths.AUTH_RESET_PASSWORD) { setBody(req) }.bodyOrThrow()

    suspend fun logout(refreshToken: String, pushToken: String? = null) {
        client.post(ApiPaths.AUTH_LOGOUT) { setBody(LogoutRequest(refreshToken, pushToken)) }.ensureSuccess()
    }

    suspend fun registerPushDevice(device: PushDeviceDto) {
        client.put(ApiPaths.ME_PUSH_DEVICES) { setBody(device) }.ensureSuccess()
    }

    suspend fun getProfile(): ProfileDto = client.get(ApiPaths.ME_PROFILE).bodyOrThrow()

    suspend fun putProfile(req: UpdateProfileRequest, expectedVersion: Long): ProfileDto =
        client.put(ApiPaths.ME_PROFILE) {
            header(ApiPaths.HEADER_IF_MATCH, "\"$expectedVersion\"")
            setBody(req)
        }.bodyOrThrow()

    suspend fun syncChanges(since: Long, limit: Int): SyncChangesDto =
        client.get(ApiPaths.SYNC_CHANGES) {
            parameter("since", since)
            parameter("limit", limit)
        }.bodyOrThrow()

    suspend fun activityDetail(id: String): ActivityDetailDto = client.get(ApiPaths.activity(id)).bodyOrThrow()

    /** All recorded metrics, reduced to at most [maxPoints] time-aligned samples. */
    suspend fun activityStreams(id: String, maxPoints: Int): ActivityStreamsDto =
        client.get(ApiPaths.activityStreams(id)) { parameter("maxPoints", maxPoints) }.bodyOrThrow()

    /** Uploads one file as multipart. The server parses it before answering, so allow minutes, not seconds. */
    suspend fun importActivities(fileName: String, bytes: ByteArray): ImportResultDto =
        client.post(ApiPaths.ACTIVITIES_IMPORT) {
            timeout {
                requestTimeoutMillis = UPLOAD_TIMEOUT_MS
                socketTimeoutMillis = UPLOAD_TIMEOUT_MS
            }
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            ApiPaths.IMPORT_FILE_PART,
                            bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString())
                                append(HttpHeaders.ContentDisposition, "filename=\"${safeFileName(fileName)}\"")
                            },
                        )
                    },
                ),
            )
        }.bodyOrThrow()

    suspend fun runningZones(): RunningZonesDto = client.get(ApiPaths.RUNNING_ZONES).bodyOrThrow()

    suspend fun planLength(goal: TrainingGoal, targetTimeSeconds: Int?): PlanLengthDto =
        client.get(ApiPaths.PLAN_LENGTH) {
            parameter("goal", goal.name)
            targetTimeSeconds?.let { parameter("targetTimeSeconds", it) }
        }.bodyOrThrow()

    /** Whole weeks from [from]'s Monday to [to]'s Sunday. */
    suspend fun calendar(from: LocalDate, to: LocalDate): CalendarDto =
        client.get(ApiPaths.CALENDAR) {
            parameter("from", from.toString())
            parameter("to", to.toString())
        }.bodyOrThrow()

    suspend fun scheduledWorkout(id: String): ScheduledWorkoutDto = client.get(ApiPaths.scheduledWorkout(id)).bodyOrThrow()

    suspend fun createScheduledWorkout(req: CreateScheduledWorkoutRequest, idempotencyKey: String): ScheduledWorkoutDto =
        client.post(ApiPaths.SCHEDULED_WORKOUTS) {
            header(ApiPaths.HEADER_IDEMPOTENCY_KEY, idempotencyKey)
            setBody(req)
        }.bodyOrThrow()

    suspend fun progress(weeks: Int): ProgressDto = client.get(ApiPaths.PROGRESS) { parameter("weeks", weeks) }.bodyOrThrow()

    suspend fun streets(left: Boolean = true): TownStreetsDto = client.get(ApiPaths.STREETS) { if (!left) parameter("left", false) }.bodyOrThrow()

    suspend fun street(name: String): StreetDto = client.get(ApiPaths.STREET) { parameter("name", name) }.bodyOrThrow()

    suspend fun runStreets(id: String): RunStreetsDto = client.get(ApiPaths.runStreets(id)).bodyOrThrow()

    suspend fun shareStreets(on: Boolean): TownStreetsDto = client.put(ApiPaths.STREETS_SHARING) { setBody(StreetSharingRequest(on)) }.bodyOrThrow()

    suspend fun townRank(): TownRankDto = client.get(ApiPaths.RANK_TOWN).bodyOrThrow()

    suspend fun joinTownRank(on: Boolean): TownRankDto = client.put(ApiPaths.RANK_TOWN) { setBody(TownRankRequest(on)) }.bodyOrThrow()

    suspend fun addActivity(activity: NewActivityRequest): ActivitySummaryDto = client.post(ApiPaths.ACTIVITIES) { setBody(activity) }.bodyOrThrow()

    suspend fun findPeople(name: String): PeopleDto = client.get(ApiPaths.PEOPLE) { parameter("q", name) }.bodyOrThrow()

    suspend fun followRequests(): PeopleDto = client.get(ApiPaths.PEOPLE_REQUESTS).bodyOrThrow()

    suspend fun answerFollower(id: String, yes: Boolean): PeopleDto = ApiPaths.peopleRequest(id).let { if (yes) client.put(it) else client.delete(it) }.bodyOrThrow()

    suspend fun person(id: String): PersonDto = client.get(ApiPaths.person(id)).bodyOrThrow()

    suspend fun follow(id: String, on: Boolean): PersonDto = ApiPaths.personFollow(id).let { if (on) client.put(it) else client.delete(it) }.bodyOrThrow()

    suspend fun removeFollower(id: String): PersonDto = client.delete(ApiPaths.personFollower(id)).bodyOrThrow()

    suspend fun followers(id: String): PeopleDto = client.get(ApiPaths.personFollowers(id)).bodyOrThrow()

    suspend fun following(id: String): PeopleDto = client.get(ApiPaths.personFollowing(id)).bodyOrThrow()

    suspend fun privacy(): PrivacyDto = client.get(ApiPaths.PEOPLE_PRIVACY).bodyOrThrow()

    suspend fun personPhoto(id: String): ByteArray = client.get(ApiPaths.personPhoto(id)).also { it.ensureSuccess() }.bodyAsBytes()

    suspend fun changePrivacy(privacy: PrivacyDto): PrivacyDto = client.put(ApiPaths.PEOPLE_PRIVACY) { setBody(privacy) }.bodyOrThrow()

    suspend fun reportCrash(report: CrashReportRequest) {
        client.post(ApiPaths.CRASHES) { setBody(report) }.ensureSuccess()
    }

    suspend fun friends(): FriendsDto = client.get(ApiPaths.FRIENDS).bodyOrThrow()

    suspend fun invite(): InviteDto = client.post(ApiPaths.FRIENDS_INVITES).bodyOrThrow()

    suspend fun addFriend(code: String): FriendsDto = client.post(ApiPaths.FRIENDS) { setBody(AddFriendRequest(code)) }.bodyOrThrow()

    suspend fun removeFriend(id: String): FriendsDto = client.delete(ApiPaths.friend(id)).bodyOrThrow()

    suspend fun rival(id: String?): FriendsDto = client.put(ApiPaths.FRIENDS_RIVAL) { setBody(RivalRequest(id)) }.bodyOrThrow()

    suspend fun sendHealth(health: HealthRequest): HealthResultDto = client.put(ApiPaths.ME_HEALTH) { setBody(health) }.bodyOrThrow()

    suspend fun forgetHealth() = client.delete(ApiPaths.ME_HEALTH).ensureSuccess()

    suspend fun awards(): WonAwardsDto = client.get(ApiPaths.FRIENDS_AWARDS).bodyOrThrow()

    suspend fun safetyLink(): SafetyLinkDto = client.get(ApiPaths.SAFETY_LINK).bodyOrThrow()

    suspend fun makeSafetyLink(): SafetyLinkDto = client.post(ApiPaths.SAFETY_LINK).bodyOrThrow()

    suspend fun dropSafetyLink(): SafetyLinkDto = client.delete(ApiPaths.SAFETY_LINK).bodyOrThrow()

    suspend fun safetyRun(run: SafetyRunRequest) = client.post(ApiPaths.SAFETY_RUN) { setBody(run) }.ensureSuccess()

    suspend fun season(): SeasonEndDto = client.get(ApiPaths.FRIENDS_SEASON).bodyOrThrow()

    suspend fun shareRuns(on: Boolean, racing: Boolean?): FriendsDto = client.put(ApiPaths.FRIENDS_SHARING) { setBody(RunSharingRequest(on, racing)) }.bodyOrThrow()

    suspend fun sayUnderRun(runId: String, text: String): FriendsDto = client.post(ApiPaths.friendsRunComments(runId)) { setBody(CommentRequest(text)) }.bodyOrThrow()

    suspend fun removeComment(id: String): FriendsDto = client.delete(ApiPaths.friendsComment(id)).bodyOrThrow()

    suspend fun ghost(runId: String): GhostDto = client.get(ApiPaths.friendsGhost(runId)).bodyOrThrow()

    suspend fun askBattle(crewId: String): FriendsDto = client.post(ApiPaths.FRIENDS_BATTLES) { setBody(BattleRequest(crewId)) }.bodyOrThrow()

    suspend fun answerBattle(id: String, yes: Boolean): FriendsDto = client.put(ApiPaths.friendsBattle(id)) { setBody(BattleAnswerRequest(yes)) }.bodyOrThrow()

    suspend fun cheer(runId: String, on: Boolean): FriendsDto = client.put(ApiPaths.friendsCheer(runId)) { setBody(CheerRequest(on)) }.bodyOrThrow()

    suspend fun startCrew(name: String): FriendsDto = client.post(ApiPaths.FRIENDS_CREW) { setBody(NewCrewRequest(name)) }.bodyOrThrow()

    suspend fun crew(id: String?): FriendsDto = client.put(ApiPaths.FRIENDS_CREW) { setBody(CrewRequest(id)) }.bodyOrThrow()

    suspend fun weather(lat: Double, lng: Double, zone: String): WeatherDto = client.get(ApiPaths.WEATHER) {
        parameter("lat", lat)
        parameter("lng", lng)
        parameter("zone", zone)
    }.bodyOrThrow()

    suspend fun replays(activityId: String): ReplaysDto = client.get(ApiPaths.activityReplays(activityId)).bodyOrThrow()

    suspend fun ownGhost(activityId: String): GhostDto = client.get(ApiPaths.activityGhost(activityId)).bodyOrThrow()

    suspend fun live(update: LiveUpdateRequest): LiveAnswerDto = client.post(ApiPaths.FRIENDS_LIVE) { setBody(update) }.bodyOrThrow()

    suspend fun shout(liveId: String, cheer: LiveCheer): FriendsDto = client.post(ApiPaths.friendsLiveCheers(liveId)) { setBody(LiveCheerRequest(cheer)) }.bodyOrThrow()

    suspend fun startRelay(legM: Int): FriendsDto = client.post(ApiPaths.FRIENDS_RELAY) { setBody(RelayRequest(legM)) }.bodyOrThrow()

    suspend fun stopRelay(): FriendsDto = client.delete(ApiPaths.FRIENDS_RELAY).bodyOrThrow()

    suspend fun townPlay(): TownPlayDto = client.get(ApiPaths.STREETS_PLAY).bodyOrThrow()

    suspend fun pickSegment(part: SegmentRequest): TownPlayDto = client.post(ApiPaths.STREET_SEGMENTS) { setBody(part) }.bodyOrThrow()

    suspend fun dropSegment(id: String): TownPlayDto = client.delete(ApiPaths.streetSegment(id)).bodyOrThrow()

    suspend fun news(): NewsDto = client.get(ApiPaths.NEWS).bodyOrThrow()

    suspend fun givePlus(friendId: String): PlusDto = client.post(ApiPaths.ME_PLUS_GIFTS) { setBody(PlusGiftRequest(friendId)) }.bodyOrThrow()

    suspend fun plus(): PlusDto = client.get(ApiPaths.ME_PLUS).bodyOrThrow()

    suspend fun bought(purchase: PlusPurchaseRequest): PlusDto = client.post(ApiPaths.ME_PLUS) { setBody(purchase) }.bodyOrThrow()

    suspend fun routeToArea(area: String): StreetRoutesDto = client.get(ApiPaths.STREET_ROUTES) { parameter("area", area) }.bodyOrThrow()

    suspend fun streetRoutes(meters: Int, loose: Boolean = false): StreetRoutesDto = client.get(ApiPaths.STREET_ROUTES) {
        parameter("meters", meters)
        if (loose) parameter("loose", true)
    }.bodyOrThrow()

    suspend fun gym(): GymLogDto = client.get(ApiPaths.GYM).bodyOrThrow()

    suspend fun saveGym(activityId: String, exercises: List<GymExerciseDto>): GymLogDto =
        client.put(ApiPaths.activityGym(activityId)) { setBody(SaveGymSessionRequest(exercises)) }.bodyOrThrow()

    suspend fun watchSets(activityId: String): WatchSetsDto = client.get(ApiPaths.activityWatchSets(activityId)).bodyOrThrow()

    suspend fun shoes(): ShoesDto = client.get(ApiPaths.ME_SHOES).bodyOrThrow()

    suspend fun addShoe(req: NewShoeRequest): ShoeDto = client.post(ApiPaths.ME_SHOES) { setBody(req) }.bodyOrThrow()

    suspend fun changeShoe(id: String, req: ShoeChangeRequest): ShoeDto = client.patch(ApiPaths.shoe(id)) { setBody(req) }.bodyOrThrow()

    suspend fun deleteShoe(id: String) = client.delete(ApiPaths.shoe(id)).ensureSuccess()

    suspend fun setActivityShoe(activityId: String, shoeId: String?): ActivityShoeDto =
        client.put(ApiPaths.activityShoe(activityId)) { setBody(ActivityShoeDto(shoeId)) }.bodyOrThrow()

    /** Streams the export ZIP into [path], never holding it in memory: with every original file it can be large. */
    suspend fun exportAccount(path: Path) = download(ApiPaths.ME_EXPORT, path)

    /** A workout as a FIT file for a Garmin watch, into [path]. */
    suspend fun workoutWatchFile(id: String, path: Path) = download(ApiPaths.scheduledWorkoutFit(id), path)

    private suspend fun download(from: String, path: Path) {
        client.prepareGet(from) {
            timeout {
                requestTimeoutMillis = UPLOAD_TIMEOUT_MS
                socketTimeoutMillis = UPLOAD_TIMEOUT_MS
            }
        }.execute { response ->
            response.ensureSuccess()
            val channel = response.bodyAsChannel()
            SystemFileSystem.sink(path).buffered().use { sink ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = channel.readAvailable(buffer, 0, buffer.size)
                    if (n < 0) break
                    sink.write(buffer, 0, n)
                }
            }
        }
    }

    suspend fun account(): AccountDto = client.get(ApiPaths.ME_ACCOUNT).bodyOrThrow()

    suspend fun updateAccount(req: UpdateAccountRequest): AccountDto = client.put(ApiPaths.ME_ACCOUNT) { setBody(req) }.bodyOrThrow()

    suspend fun agree(version: Int): AccountDto = client.put(ApiPaths.ME_TERMS) { setBody(AgreeRequest(version)) }.bodyOrThrow()

    suspend fun blocked(): List<BlockedDto> = client.get(ApiPaths.SAFETY_BLOCKS).bodyOrThrow()

    suspend fun block(person: String): List<BlockedDto> = client.post(ApiPaths.SAFETY_BLOCKS) { setBody(BlockRequest(person)) }.bodyOrThrow()

    suspend fun unblock(person: String): List<BlockedDto> = client.delete(ApiPaths.safetyBlock(person)).bodyOrThrow()

    suspend fun report(req: ReportRequest) {
        client.post(ApiPaths.SAFETY_REPORTS) { setBody(req) }.ensureSuccess()
    }

    /** Your profile picture, unless it is still the one with [tag]. */
    suspend fun photo(tag: String?): PhotoAnswer {
        val response = client.get(ApiPaths.ME_PHOTO) { tag?.let { header(HttpHeaders.IfNoneMatch, it) } }
        return when (response.status) {
            HttpStatusCode.NotModified -> PhotoAnswer.Same
            HttpStatusCode.NotFound -> PhotoAnswer.None
            else -> {
                response.ensureSuccess()
                PhotoAnswer.New(response.headers[HttpHeaders.ETag].orEmpty(), response.bodyAsBytes())
            }
        }
    }

    suspend fun setPhoto(jpeg: ByteArray) {
        client.post(ApiPaths.ME_PHOTO) { setBody(photoForm(jpeg)) }.ensureSuccess()
    }

    private fun photoForm(jpeg: ByteArray) = MultiPartFormDataContent(
        formData {
            append(
                ApiPaths.IMPORT_FILE_PART,
                jpeg,
                Headers.build {
                    append(HttpHeaders.ContentType, ContentType.Image.JPEG.toString())
                    append(HttpHeaders.ContentDisposition, "filename=\"photo.jpg\"")
                },
            )
        },
    )

    suspend fun deleteActivity(id: String) = client.delete(ApiPaths.activity(id)).ensureSuccess()

    suspend fun changeActivity(id: String, req: ActivityChangeRequest): ActivitySummaryDto = client.put(ApiPaths.activity(id)) { setBody(req) }.bodyOrThrow()

    suspend fun addActivityPhoto(id: String, jpeg: ByteArray): ActivitySummaryDto =
        client.post(ApiPaths.activityPhotos(id)) { setBody(photoForm(jpeg)) }.bodyOrThrow()

    suspend fun activityPhoto(id: String, photo: String): ByteArray =
        client.get(ApiPaths.activityPhoto(id, photo)).also { it.ensureSuccess() }.bodyAsBytes()

    suspend fun removeActivityPhoto(id: String, photo: String): ActivitySummaryDto = client.delete(ApiPaths.activityPhoto(id, photo)).bodyOrThrow()

    suspend fun removePhoto() = client.delete(ApiPaths.ME_PHOTO).ensureSuccess()

    /** No `Idempotency-Key`, as for [deleteAccount]. */
    suspend fun changePassword(req: ChangePasswordRequest) {
        client.post(ApiPaths.ME_PASSWORD) { setBody(req) }.ensureSuccess()
    }

    /** No `Idempotency-Key`: the server keeps no fingerprint of a request carrying a password. */
    suspend fun deleteAccount(password: String) {
        client.post(ApiPaths.ME_DELETE) { setBody(DeleteAccountRequest(password)) }.ensureSuccess()
    }

    suspend fun integrations(): List<IntegrationDto> = client.get(ApiPaths.INTEGRATIONS).bodyOrThrow()

    suspend fun connectGarmin(): ConnectIntegrationDto = client.post(ApiPaths.GARMIN_CONNECT).bodyOrThrow()

    /** The server asks Garmin and downloads new files before it answers, so allow more than for other requests. */
    suspend fun syncGarmin(): GarminSyncDto = client.post(ApiPaths.GARMIN_SYNC) {
        timeout {
            requestTimeoutMillis = GARMIN_TIMEOUT_MS
            socketTimeoutMillis = GARMIN_TIMEOUT_MS
        }
    }.bodyOrThrow()

    /** No `Idempotency-Key`: the server keeps no fingerprint of a request carrying a key. It asks Garmin before it answers. */
    suspend fun setGarminKey(apiKey: String): IntegrationDto = client.post(ApiPaths.GARMIN_KEY) {
        setBody(GarminKeyRequest(apiKey))
        timeout {
            requestTimeoutMillis = GARMIN_TIMEOUT_MS
            socketTimeoutMillis = GARMIN_TIMEOUT_MS
        }
    }.bodyOrThrow()

    suspend fun disconnectGarmin() {
        client.delete(ApiPaths.INTEGRATION_GARMIN).ensureSuccess()
    }

    suspend fun intervals(): IntervalsDto = client.get(ApiPaths.INTEGRATION_INTERVALS).bodyOrThrow()

    /**
     * No `Idempotency-Key`: the server keeps no fingerprint of a request carrying a key. The server asks
     * intervals.icu before it answers, so allow more than for other requests.
     */
    suspend fun connectIntervals(apiKey: String): IntervalsDto = client.post(ApiPaths.INTERVALS_CONNECT) {
        setBody(ConnectIntervalsRequest(apiKey))
        timeout {
            requestTimeoutMillis = GARMIN_TIMEOUT_MS
            socketTimeoutMillis = GARMIN_TIMEOUT_MS
        }
    }.bodyOrThrow()

    suspend fun checkIntervals(): IntervalsDto = client.post(ApiPaths.INTERVALS_CHECK) {
        timeout {
            requestTimeoutMillis = GARMIN_TIMEOUT_MS
            socketTimeoutMillis = GARMIN_TIMEOUT_MS
        }
    }.bodyOrThrow()

    /** Sends what [path] names, a plan or a workout, or takes it off; done when the server answers. */
    suspend fun chooseForIntervals(path: String, send: Boolean): IntervalsDto = client.request(path) {
        method = if (send) HttpMethod.Put else HttpMethod.Delete
        timeout {
            requestTimeoutMillis = GARMIN_TIMEOUT_MS
            socketTimeoutMillis = GARMIN_TIMEOUT_MS
        }
    }.bodyOrThrow()

    suspend fun disconnectIntervals() {
        client.delete(ApiPaths.INTEGRATION_INTERVALS) {
            timeout {
                requestTimeoutMillis = GARMIN_TIMEOUT_MS
                socketTimeoutMillis = GARMIN_TIMEOUT_MS
            }
        }.ensureSuccess()
    }

    suspend fun updateScheduledWorkout(id: String, req: UpdateScheduledWorkoutRequest, expectedVersion: Long): ScheduledWorkoutDto =
        client.patch(ApiPaths.scheduledWorkout(id)) {
            header(ApiPaths.HEADER_IF_MATCH, "\"$expectedVersion\"")
            setBody(req)
        }.bodyOrThrow()

    suspend fun deleteScheduledWorkout(id: String) {
        client.delete(ApiPaths.scheduledWorkout(id)).ensureSuccess()
    }

    suspend fun skipWorkout(id: String): ScheduledWorkoutDto = client.post(ApiPaths.scheduledWorkoutSkip(id)).bodyOrThrow()

    suspend fun unskipWorkout(id: String): ScheduledWorkoutDto = client.post(ApiPaths.scheduledWorkoutUnskip(id)).bodyOrThrow()

    suspend fun setWorkoutFeeling(id: String, feeling: RunFeeling): ScheduledWorkoutDto =
        client.put(ApiPaths.scheduledWorkoutFeeling(id)) { setBody(SetFeelingRequest(feeling)) }.bodyOrThrow()

    suspend fun matchWorkout(id: String, activityId: String): ScheduledWorkoutDto =
        client.post(ApiPaths.scheduledWorkoutMatch(id)) { setBody(MatchActivityRequest(activityId)) }.bodyOrThrow()

    suspend fun unmatchWorkout(id: String): ScheduledWorkoutDto = client.post(ApiPaths.scheduledWorkoutUnmatch(id)).bodyOrThrow()

    suspend fun declineMatch(id: String, activityId: String): ScheduledWorkoutDto =
        client.post(ApiPaths.scheduledWorkoutDecline(id)) { setBody(MatchActivityRequest(activityId)) }.bodyOrThrow()

    suspend fun workoutComparison(id: String): WorkoutComparisonDto = client.get(ApiPaths.scheduledWorkoutComparison(id)).bodyOrThrow()

    suspend fun plans(): PlanListDto = client.get(ApiPaths.PLANS).bodyOrThrow()

    suspend fun plan(id: String): PlanDto = client.get(ApiPaths.plan(id)).bodyOrThrow()

    suspend fun createPlanDraft(req: CreatePlanDraftRequest): PlanDto = client.post(ApiPaths.PLAN_DRAFTS) { setBody(req) }.bodyOrThrow()

    suspend fun approvePlan(id: String): PlanDto = client.post(ApiPaths.planApprove(id)).bodyOrThrow()

    suspend fun pausePlan(id: String): PlanDto = client.post(ApiPaths.planPause(id)).bodyOrThrow()

    suspend fun setPlanStrength(id: String, perWeek: Int): PlanDto =
        client.put(ApiPaths.planStrength(id)) { setBody(SetPlanStrengthRequest(perWeek)) }.bodyOrThrow()

    suspend fun reshapePlan(id: String, req: ReshapePlanRequest): PlanDto = client.post(ApiPaths.planReshape(id)) { setBody(req) }.bodyOrThrow()

    suspend fun resumePlan(id: String): PlanDto = client.post(ApiPaths.planResume(id)).bodyOrThrow()

    suspend fun journeys(): JourneysDto = client.get(ApiPaths.JOURNEYS).bodyOrThrow()

    suspend fun cities(query: String): CitiesDto = client.get(ApiPaths.CITIES) { if (query.isNotEmpty()) parameter("q", query) }.bodyOrThrow()

    suspend fun startJourney(cityId: String) {
        client.post(ApiPaths.JOURNEYS) { setBody(NewJourneyRequest(cityId)) }.ensureSuccess()
    }

    suspend fun deleteJourney(id: String) {
        client.delete(ApiPaths.journey(id)).ensureSuccess()
    }

    suspend fun planLetter(planId: String): PlanLetterDto = client.get(ApiPaths.planLetter(planId)).bodyOrThrow()

    suspend fun writePlanLetter(planId: String, text: String): PlanLetterDto =
        client.post(ApiPaths.planLetter(planId)) { setBody(NewLetterRequest(text)) }.bodyOrThrow()

    /** This app knows the suggestions that build the plan anew, and says so. */
    suspend fun planAdvice(): PlanAdviceDto = client.get(ApiPaths.PLAN_ADVICE) { parameter("reshape", true) }.bodyOrThrow()

    suspend fun answerAdvice(id: String, accept: Boolean): PlanAdviceDto =
        client.post(if (accept) ApiPaths.PLAN_ADVICE_ACCEPT else ApiPaths.PLAN_ADVICE_DECLINE) {
            parameter("reshape", true)
            setBody(AdviceAnswerRequest(id))
        }.bodyOrThrow()

    suspend fun startBreak(req: CreatePlanBreakRequest): PlanBreakDto = client.post(ApiPaths.PLAN_BREAKS) { setBody(req) }.bodyOrThrow()

    suspend fun endBreak(id: String) {
        client.delete(ApiPaths.planBreak(id)).ensureSuccess()
    }

    suspend fun deletePastPlan(id: String) {
        client.delete(ApiPaths.pastPlan(id)).ensureSuccess()
    }

    suspend fun deletePlan(id: String) {
        client.delete(ApiPaths.plan(id)).ensureSuccess()
    }

    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
        ensureSuccess()
        return body()
    }

    private suspend fun HttpResponse.ensureSuccess() {
        if (status.isSuccess()) return
        val problem = runCatching {
            ContractsJson.decodeFromString(ApiProblem.serializer(), bodyAsText())
        }.getOrNull()
        throw ApiCallException(status.value, problem)
    }
}
