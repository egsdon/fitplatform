package io.fitplatform.shared

import kotlinx.datetime.LocalDate

/**
 * The page a notification opens, as a link: `fitplatform://open/run/<id>`. Any app on the phone can send one, so it only
 * ever shows a page, and what it names is checked.
 */
data class AppPage(val kind: Kind, val about: String? = null) {
    enum class Kind(val path: String, internal val takes: Takes = Takes.NOTHING) {
        RUN("run", Takes.ID),
        WORKOUT("workout", Takes.ID),
        WEEK("week", Takes.DAY),
        SEASON("season", Takes.DAY),
        FRIENDS("friends"),
        PEOPLE("people"),
        STREETS("streets"),
        PLUS("plus"),
    }

    internal enum class Takes { NOTHING, ID, DAY }

    val url: String get() = START + kind.path + about?.let { "/$it" }.orEmpty()

    companion object {
        private const val START = "${AppLinks.SCHEME}://open/"
        private val ID = Regex("[A-Za-z0-9-]{1,64}")

        fun of(url: String): AppPage? {
            if (!url.startsWith(START)) return null
            val parts = url.removePrefix(START).split('/')
            val kind = Kind.entries.firstOrNull { it.path == parts[0] } ?: return null
            val about = parts.getOrNull(1)
            val fits = parts.size <= 2 && when (kind.takes) {
                Takes.NOTHING -> about == null
                Takes.ID -> about != null && ID.matches(about)
                Takes.DAY -> about != null && runCatching { LocalDate.parse(about) }.isSuccess
            }
            return if (fits) AppPage(kind, about) else null
        }
    }
}
