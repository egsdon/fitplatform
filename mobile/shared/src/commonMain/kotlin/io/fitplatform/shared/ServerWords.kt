package io.fitplatform.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.fitplatform.domain.ErrorWords
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.voice_language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.MissingResourceException
import org.jetbrains.compose.resources.stringResource

/**
 * What the server and the shared checks say in English, in the phone's language, from its list in files/server-words.
 * A sentence that isn't in there stays as it is.
 */
internal class ServerWords(list: String) {
    private val whole = HashMap<String, String>()
    private val withParts = ArrayList<Pair<Regex, String>>()

    init {
        for (line in list.lineSequence()) {
            val at = line.indexOf(" = ")
            if (at < 0 || line.startsWith("#")) continue
            val (english, ours) = line.substring(0, at) to line.substring(at + 3).trim()
            if ('{' in english) withParts += Regex(PART.split(english).joinToString("(.+?)") { Regex.escape(it) }) to ours else whole[english] = ours
        }
    }

    /** Two notes can come as one text: when it isn't known as a whole, each of its sentences may be. */
    fun of(text: String): String = one(text) ?: text.split(". ").takeIf { it.size > 1 }?.map { one(it) ?: return text }?.joinToString(". ") ?: text

    private fun one(text: String): String? {
        val said = text.removeSuffix(".")
        val ours = whole[said] ?: withParts.firstNotNullOfOrNull { (english, ours) ->
            english.matchEntire(said)?.let { m -> PART.replace(ours) { m.groupValues[it.groupValues[1].toInt()] } }
        }
        return if (said == text) ours else ours?.plus(".")
    }

    private companion object {
        val PART = Regex("\\{(\\d)\\}")
    }
}

/** Reads the list of the phone's language, a moment after the first frame. English needs none. */
@Composable
internal fun ServerWording() {
    val language = stringResource(Res.string.voice_language).substringBefore('-')
    LaunchedEffect(language) {
        val words = if (language.isEmpty() || language == "en") null else withContext(Dispatchers.Default) {
            try {
                ServerWords(Res.readBytes("files/server-words/$language.txt").decodeToString())
            } catch (_: MissingResourceException) {
                null
            }
        }
        ErrorWords.said = words?.let { it::of } ?: { it }
    }
}
