package io.fitplatform.backend.friends

import io.fitplatform.backend.legal.Markdown.escape
import io.fitplatform.backend.legal.webPage
import io.fitplatform.backend.safety.SafetyLinks
import io.fitplatform.backend.safety.Watched
import io.fitplatform.contracts.api.ApiPaths
import java.util.Locale
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.servlet.function.RouterFunction
import org.springframework.web.servlet.function.RouterFunctions
import org.springframework.web.servlet.function.ServerRequest
import org.springframework.web.servlet.function.ServerResponse

/** Web pages for people without the app, open to whoever was sent their address: an invite, and a runner's safety page. */
@Configuration
class OpenPages(private val invites: Invites, private val safety: SafetyLinks) {
    @Bean
    fun openRoutes(): RouterFunction<ServerResponse> = RouterFunctions.route()
        .GET(ApiPaths.INVITE_PAGE) { invite(it) }
        .GET(ApiPaths.WATCH_PAGE) { watch(it) }
        .build()

    private fun invite(request: ServerRequest): ServerResponse {
        val words = Words.of(request)
        val code = request.pathVariable("code").uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(MOST_LETTERS)
        val from = invites.from(code)?.let(::first) ?: return page(HttpStatus.NOT_FOUND, words, words.oldInvite, "<p>${words.oldInviteText}</p>")
        val shown = code.chunked(code.length / 2).joinToString("-")
        return page(
            HttpStatus.OK, words, words.invite.format(from),
            """<p>${words.inviteText}</p><a class="button" href="fitplatform://invite/$shown">${words.open}</a><p><em>${words.noApp.format(escape(from))}</em></p>""",
        )
    }

    private fun watch(request: ServerRequest): ServerResponse {
        val words = Words.of(request)
        val w = safety.watch(request.pathVariable("token")) ?: return page(HttpStatus.NOT_FOUND, words, words.oldLink, "<p>${words.oldLinkText}</p>")
        val name = first(w.name)
        return when (w) {
            is Watched.Home -> page(HttpStatus.OK, words, words.notOut.format(name), "<p>${words.notOutText}</p>", AGAIN_S)
            is Watched.Out -> page(HttpStatus.OK, words, words.out.format(name), "<p>${words.since.format(w.since)}</p><p class=\"code\">${w.distance}</p><p><em>${words.heard(w.minutesAgo)}</em></p>", AGAIN_S)
            is Watched.Quiet -> page(
                HttpStatus.OK, words, words.quiet.format(name),
                "<p>${words.quietText.format(w.heard)}</p>" +
                    w.place?.let { (lat, lng) -> """<a class="button" rel="noreferrer" href="https://www.openstreetmap.org/?mlat=$lat&amp;mlon=$lng#map=16/$lat/$lng">${words.lastPlace}</a>""" }.orEmpty(),
                AGAIN_S,
            )
            is Watched.Done -> page(HttpStatus.OK, words, words.done.format(name), "<p>${words.doneText.format(w.at)}</p><p class=\"code\">${w.distance}</p>")
        }
    }

    private fun first(name: String) = name.trim().substringBefore(' ')

    private fun page(status: HttpStatus, words: Words, title: String, body: String, again: Int? = null): ServerResponse =
        ServerResponse.status(status).contentType(MediaType("text", "html", Charsets.UTF_8)).header("X-Robots-Tag", "noindex")
            .body(webPage(title, "<h1>${escape(title)}</h1>$body", words.language, again))

    /** In the reader's language, as their browser says; the only texts of the server that people without the app read. */
    private enum class Words(
        val language: String, val invite: String, val inviteText: String, val open: String, val noApp: String, val oldInvite: String, val oldInviteText: String,
        val oldLink: String, val oldLinkText: String, val notOut: String, val notOutText: String, val out: String, val since: String,
        val now: String, val ago: String, val quiet: String, val quietText: String, val lastPlace: String, val done: String, val doneText: String,
    ) {
        EN(
            "en", "%s invites you to run", "Open the app and you are friends on Streethold.", "Open the app", "No app yet? Ask %s for it, then open this link again.", "This invite no longer works", "It was used, or is older than two weeks. Ask for a new one.",
            "This link no longer works", "Ask for the new one.", "%s isn't out running", "When a run starts, you see it here.", "%s is out running", "Since %s",
            "Heard from just now", "Last heard from %d min ago", "No word from %s", "The last sign was at %s. The battery may be empty, or there is no signal.", "Where the phone was last", "%s has finished", "The run ended at %s.",
        ),
        SQ(
            "sq", "%s të fton të vraposh", "Hape aplikacionin dhe bëheni shokë në Streethold.", "Hape aplikacionin", "Nuk e ke aplikacionin? Kërkoja: %s, pastaj hape përsëri këtë link.", "Kjo ftesë nuk vlen më", "Është përdorur, ose është më e vjetër se dy javë. Kërko një të re.",
            "Ky link nuk vlen më", "Kërko linkun e ri.", "%s nuk është duke vrapuar", "Kur të nisë një vrapim, e sheh këtu.", "%s është duke vrapuar", "Që nga ora %s",
            "Sinjali i fundit: tani", "Sinjali i fundit: para %d min", "Asnjë sinjal nga %s", "Sinjali i fundit erdhi në orën %s. Mund të jetë mbaruar bateria, ose nuk ka rrjet.", "Ku ishte telefoni së fundi", "%s e përfundoi vrapimin", "Vrapimi mbaroi në orën %s.",
        ),
        DE(
            "de", "%s lädt dich zum Laufen ein", "Öffne die App, und ihr seid Freunde auf Streethold.", "App öffnen", "Noch keine App? Frag %s danach und öffne dann diesen Link noch einmal.", "Diese Einladung gilt nicht mehr", "Sie wurde benutzt oder ist älter als zwei Wochen. Bitte um eine neue.",
            "Dieser Link gilt nicht mehr", "Bitte um den neuen.", "%s läuft gerade nicht", "Sobald ein Lauf beginnt, siehst du ihn hier.", "%s ist beim Laufen", "Seit %s Uhr",
            "Letztes Zeichen gerade eben", "Letztes Zeichen vor %d Min.", "Kein Zeichen von %s", "Das letzte kam um %s Uhr. Vielleicht ist der Akku leer, oder es gibt keinen Empfang.", "Wo das Handy zuletzt war", "%s ist fertig", "Der Lauf endete um %s Uhr.",
        );

        fun heard(minutes: Int) = if (minutes < 2) now else ago.format(minutes)

        companion object {
            fun of(request: ServerRequest): Words = request.headers().acceptLanguage().firstNotNullOfOrNull { range -> entries.firstOrNull { Locale.forLanguageTag(range.range).language == it.language } } ?: EN
        }
    }

    private companion object {
        const val MOST_LETTERS = 16

        /** The page looks again by itself. */
        const val AGAIN_S = 60
    }
}
