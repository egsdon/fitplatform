package io.fitplatform.backend.admin

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** The admin panel is a page of the server itself, so these stay out of what the apps share. */
object AdminPaths {
    /** The page. */
    const val PAGE = "/admin"
    const val BASE = "${ApiPaths.BASE}/admin"
    const val OVERVIEW = "$BASE/overview"
    const val PEOPLE = "$BASE/people"
    const val PERSON = "$PEOPLE/{id}"
    const val EXPORT = "$BASE/export"
    const val NUMBERS = "$BASE/numbers"
    const val SERVER = "$BASE/server"
    const val LOG = "$BASE/log"
    const val CREWS = "$BASE/crews"
    const val CREW = "$CREWS/{id}"
    const val REPORTS = "$BASE/reports"
    const val REPORT = "$REPORTS/{id}"
    const val SWITCHES = "$BASE/switches"
    const val ONLINE = "$BASE/online"
    const val MESSAGE = "$BASE/message"
    const val CRASHES = "$BASE/crashes"
}

/** Counts only: nobody's routes or health data. */
@Serializable
data class AdminOverviewDto(
    val accounts: Int,
    val newThisWeek: Int,
    /** Opened the app in the last 7 days. */
    val activeThisWeek: Int,
    val activities: Int,
    val shutOut: Int,
    val openReports: Int,
    /** Opened the app today, by the server's clock (UTC). */
    val today: Int,
    /** Friends can watch them run right now. */
    val outNow: Int,
    val plusPaid: Int,
    val plusGiven: Int,
    val switches: List<AdminSwitchDto>,
    /** On everyone's Home now. */
    val message: AdminMessageDto? = null,
    /** What admins did last, newest first. */
    val log: List<AdminLogDto>,
)

@Serializable
data class AdminMessageDto(val text: String, @Serializable(with = IsoInstantSerializer::class) val until: Instant)

/** `PUT`: replaces the one before. */
@Serializable
data class AdminMessageRequest(val text: String, val days: Int = 7) {
    companion object {
        const val MOST = 160
    }
}

/** Who has the app in front of them now, and how many friends can watch running. */
@Serializable
data class AdminOnlineDto(val people: List<AdminNameDto>, val outNow: Int)

/** [works] is false when the server can't do it, such as open sign-up without a mail account. */
@Serializable
data class AdminSwitchDto(val name: Switch, val on: Boolean, val works: Boolean = true)

@Serializable
data class AdminSwitchRequest(val name: Switch, val on: Boolean)

@Serializable
data class AdminLogDto(val n: Long, @Serializable(with = IsoInstantSerializer::class) val at: Instant, val admin: String, val action: String, val about: String? = null)

@Serializable
data class AdminPersonDto(
    val id: String,
    val name: String,
    val email: String,
    @Serializable(with = IsoInstantSerializer::class) val joinedAt: Instant,
    @Serializable(with = IsoInstantSerializer::class) val lastSeenAt: Instant? = null,
    val activities: Int,
    val shutOut: Boolean,
    val admin: Boolean,
    /** In the server's own settings: nobody can change them here. */
    val owner: Boolean,
    @Serializable(with = IsoInstantSerializer::class) val plusGiftUntil: Instant? = null,
    /** Bought in a store. */
    @Serializable(with = IsoInstantSerializer::class) val plusPaidUntil: Instant? = null,
    /** Has the app in front of them now. */
    val online: Boolean = false,
)

enum class PersonAction {
    SHUT_OUT,
    LET_IN,
    SIGN_OUT,

    /** For [AdminPersonRequest.days]. */
    GIVE_PLUS,
    TAKE_PLUS,

    /** For a name that breaks the rules. */
    CLEAR_NAME,

    /** Only the owner can. */
    MAKE_ADMIN,
    TAKE_ADMIN,

    /** Everything of theirs, for good. Needs their email in [AdminPersonRequest.confirm]. */
    DELETE,
}

@Serializable
data class AdminPersonRequest(val action: PersonAction, val confirm: String? = null, val days: Int = 365)

@Serializable
data class AdminReportDto(
    val id: String,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    val reason: String,
    /** Who it is about, and their name when it was reported. */
    val person: String,
    val email: String,
    val name: String,
    /** The comment as it was; null when it is about the person. */
    val words: String? = null,
    /** Who reported it; null once their account is gone. */
    val by: String? = null,
    /** What was decided, when and by whom, once it is. */
    val outcome: String? = null,
    @Serializable(with = IsoInstantSerializer::class) val doneAt: Instant? = null,
    val doneBy: String? = null,
)

enum class ReportAction {
    /** Nothing wrong with it. */
    KEEP,

    /** Takes the comment away, or the name. */
    REMOVE,

    /** That, and their account is closed. */
    REMOVE_AND_SHUT_OUT,
}

@Serializable
data class AdminReportRequest(val action: ReportAction)

/** Whom the list of people shows. */
enum class PeopleShown {
    ALL,

    /** Opened the app in the last 7 days. */
    ACTIVE,

    /** Not in the last 30. */
    QUIET,
    PLUS,
    ONLINE,
    ADMINS,
    CLOSED,
}

enum class PeopleSort { NEWEST, LAST_SEEN, ACTIVITIES, NAME }

/** [total] is how many there are; [people] a page of them. */
@Serializable
data class AdminPeopleDto(val total: Int, val people: List<AdminPersonDto>)

/** Everything the panel knows about someone: counts, never where they run or anything about their health. */
@Serializable
data class AdminPersonPageDto(
    val person: AdminPersonDto,
    @Serializable(with = IsoInstantSerializer::class) val agreedAt: Instant? = null,
    val activitiesLately: Int,
    /** Recorded with the app; the others came from a watch or a file. */
    val recorded: Int,
    @Serializable(with = IsoInstantSerializer::class) val lastActivityAt: Instant? = null,
    val plan: Boolean,
    val friends: List<AdminNameDto>,
    val crew: String? = null,
    /** Whose code they used to join or to become friends first. */
    val invitedBy: AdminNameDto? = null,
    /** How many used theirs. */
    val invited: Int,
    val comments: Int,
    val garmin: Boolean,
    val intervals: Boolean,
    /** Phones that get pushes: ANDROID, IOS. */
    val phones: List<String>,
    /** Places they are signed in. */
    val signIns: Int,
    /** How many people blocked them. */
    val blockedBy: Int,
    val reports: List<AdminReportDto>,
    val log: List<AdminLogDto>,
)

@Serializable
data class AdminNameDto(val id: String, val name: String)

@Serializable
data class AdminDayDto(
    val day: LocalDate,
    val joined: Int,
    /** People who opened the app. */
    val people: Int,
    val activities: Int,
)

/** What people use, and how many do. */
enum class Used { PLAN, FRIENDS, CREW, SHARES_RUNS, TOWN, GARMIN, INTERVALS, ANDROID_PUSH, IPHONE_PUSH }

@Serializable
data class AdminUsedDto(val what: Used, val people: Int)

/** Each day by the server's clock (UTC), the oldest first, today last. */
@Serializable
data class AdminNumbersDto(val days: List<AdminDayDto>, val used: List<AdminUsedDto>, val recorded: Int, val fromGarmin: Int, val fromFiles: Int)

@Serializable
data class AdminServerDto(
    @Serializable(with = IsoInstantSerializer::class) val upSince: Instant,
    val memoryUsedMb: Int,
    val memoryMostMb: Int,
    val diskFreeMb: Int,
    val diskMb: Int,
    val databaseMb: Int,
    /** Since it started. */
    val requests: Long,
    /** Those it couldn't answer because of a mistake of its own. */
    val failed: Long,
    val averageMs: Double,
    /** The addresses that take longest, on average. */
    val slowest: List<AdminAddressDto>,
    val parts: List<AdminPartDto>,
    /** Warnings and errors since it started, the newest first. */
    val problems: List<AdminProblemDto>,
)

@Serializable
data class AdminAddressDto(val address: String, val times: Long, val averageMs: Double, val mostMs: Double)

/** Parts that need a key or an account in the server's settings. */
enum class ServerPart { MAIL, ANDROID_PUSH, IPHONE_PUSH, GARMIN, OWN_MAP }

@Serializable
data class AdminPartDto(val part: ServerPart, val on: Boolean)

@Serializable
data class AdminProblemDto(@Serializable(with = IsoInstantSerializer::class) val at: Instant, val error: Boolean, val where: String, val text: String)

/** The app stopped by itself in the same place [times] times, for [people] of them. [version] and [device] are the last one's. */
@Serializable
data class AdminCrashDto(
    val error: String,
    val stack: String,
    val platform: String,
    val times: Int,
    val people: Int,
    @Serializable(with = IsoInstantSerializer::class) val last: Instant,
    val version: String,
    val device: String,
)

@Serializable
data class AdminCrewDto(val id: String, val name: String, @Serializable(with = IsoInstantSerializer::class) val since: Instant, val members: List<AdminNameDto>)

enum class CrewAction {
    /** For a name that breaks the rules. */
    CLEAR_NAME,
    CLOSE,
}

@Serializable
data class AdminCrewRequest(val action: CrewAction)
