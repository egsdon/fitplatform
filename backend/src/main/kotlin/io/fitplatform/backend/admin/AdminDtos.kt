package io.fitplatform.backend.admin

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** The admin panel is a page of the server itself, so these stay out of what the apps share. */
object AdminPaths {
    /** The page. */
    const val PAGE = "/admin"
    const val BASE = "${ApiPaths.BASE}/admin"
    const val OVERVIEW = "$BASE/overview"
    const val PEOPLE = "$BASE/people"
    const val PERSON = "$PEOPLE/{id}"
    const val REPORTS = "$BASE/reports"
    const val REPORT = "$REPORTS/{id}"
    const val SWITCHES = "$BASE/switches"
}

/** Counts only: nobody's routes or health data. */
@Serializable
data class AdminOverviewDto(
    val accounts: Int,
    val newThisWeek: Int,
    /** Recorded or brought in an activity in the last 7 days. */
    val activeThisWeek: Int,
    val activities: Int,
    val shutOut: Int,
    val openReports: Int,
    val switches: List<AdminSwitchDto>,
    /** What admins did last, newest first. */
    val log: List<AdminLogDto>,
)

/** [works] is false when the server can't do it, such as open sign-up without a mail account. */
@Serializable
data class AdminSwitchDto(val name: Switch, val on: Boolean, val works: Boolean = true)

@Serializable
data class AdminSwitchRequest(val name: Switch, val on: Boolean)

@Serializable
data class AdminLogDto(@Serializable(with = IsoInstantSerializer::class) val at: Instant, val admin: String, val action: String, val about: String? = null)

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
)

enum class PersonAction {
    SHUT_OUT,
    LET_IN,
    SIGN_OUT,

    /** A year of it. */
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
data class AdminPersonRequest(val action: PersonAction, val confirm: String? = null)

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
