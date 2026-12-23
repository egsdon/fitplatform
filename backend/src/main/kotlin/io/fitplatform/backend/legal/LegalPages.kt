package io.fitplatform.backend.legal

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType
import org.springframework.web.servlet.function.RouterFunction
import org.springframework.web.servlet.function.RouterFunctions
import org.springframework.web.servlet.function.ServerResponse

/** Who runs this server, for the pages below. */
@ConfigurationProperties("fitplatform.legal")
data class LegalProperties(val name: String = "", val contact: String = "", val country: String = "")

/** The terms, the privacy policy, the rules, and how to delete an account: docs/legal, as web pages open to anyone. */
@Configuration
class LegalPages(private val props: LegalProperties) {
    @Bean
    fun legalRoutes(): RouterFunction<ServerResponse> {
        val pages = PAGES.mapValues { (_, file) -> page(ClassPathResource("legal/$file.md").inputStream.bufferedReader().use { it.readText() }) }
        val style = ClassPathResource("legal/legal.css").inputStream.bufferedReader().use { it.readText() }
        val routes = RouterFunctions.route().GET("/legal/legal.css") { ServerResponse.ok().contentType(MediaType("text", "css")).body(style) }
        pages.forEach { (path, html) -> routes.GET("/legal/$path") { ServerResponse.ok().contentType(MediaType("text", "html", Charsets.UTF_8)).body(html) } }
        return routes.build()
    }

    private fun page(markdown: String): String {
        val filled = markdown
            .replace("{{name}}", props.name.ifBlank { "the person who invited you" })
            .replace("{{contact}}", props.contact.ifBlank { "the person who invited you" })
            .replace("{{country}}", props.country.ifBlank { "the country where that person lives" })
        val title = filled.lineSequence().first().removePrefix("# ")
        return webPage(title, Markdown.html(filled))
    }

    private companion object {
        val PAGES = mapOf("terms" to "terms", "privacy" to "privacy-policy", "rules" to "community-rules", "delete-account" to "delete-account")
    }
}

/** A page of this server's own, [body] being HTML. [again]: seconds until it loads itself anew. */
internal fun webPage(title: String, body: String, language: String = "en", again: Int? = null): String {
    val refresh = again?.let { """<meta http-equiv="refresh" content="$it">""" }.orEmpty()
    return """<!doctype html><html lang="$language"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">$refresh<title>${Markdown.escape(title)} - FitPlatform</title><link rel="stylesheet" href="/legal/legal.css"></head><body><main>$body</main></body></html>"""
}

/** The little Markdown those pages use: headings, lists, paragraphs, bold, italics and links. */
internal object Markdown {
    fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun html(markdown: String): String = markdown.trim().split(Regex("\n\\s*\n")).joinToString("") { block ->
        val lines = block.trim().lines()
        val first = lines.first()
        when {
            first.startsWith("#") -> first.takeWhile { it == '#' }.length.let { "<h$it>${line(first.drop(it).trim())}</h$it>" }
            first.startsWith("- ") -> "<ul>${lines.joinToString("") { "<li>${line(it.removePrefix("- "))}</li>" }}</ul>"
            else -> "<p>${line(lines.joinToString(" "))}</p>"
        }
    }

    private fun line(text: String) = escape(text)
        .replace(Regex("\\[([^]]+)]\\(([^)]+)\\)"), "<a href=\"$2\">$1</a>")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "<strong>$1</strong>")
        .replace(Regex("\\*([^*]+)\\*"), "<em>$1</em>")
}
