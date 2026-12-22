package io.fitplatform.shared

import androidx.compose.runtime.Composable
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.decimal_point
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getStringArray
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/**
 * Text a ViewModel or a format object hands its screen. A string from strings.xml (or formats.xml) stays a reference
 * with its arguments until the screen draws it, so it shows in the phone's language; text that comes finished, such
 * as an error from the server, is [Plain]. Values compare by content, so tests can check which message was chosen.
 */
sealed interface UiText {
    data class Plain(val text: String) : UiText

    /** [args] may be [UiText] themselves; they are resolved first. */
    data class Of(val res: StringResource, val args: List<Any> = emptyList()) : UiText

    /** One of a `<plurals>`, chosen by [count]; its text gets [count] as `%1$d`. */
    data class Counted(val res: PluralStringResource, val count: Int) : UiText

    /** Sentences shown together, in order. */
    data class Joined(val parts: List<UiText>, val separator: String = " ") : UiText

    /** A number written with "." as its decimal point ("5.20"), shown with the language's (`decimal_point`). */
    data class Number(val text: String) : UiText

    /** One of a `<string-array>`: the one [seed] falls on. */
    data class OneOf(val res: StringArrayResource, val seed: Int) : UiText

    /** [text] with its spaces made non-breaking, so a line breaks only around it. */
    data class NoBreak(val text: UiText) : UiText
}

fun uiText(res: StringResource, vararg args: Any): UiText = UiText.Of(res, args.toList())

/** Parts shown in a line, "3 runs · 2:10:00 · 24.10 km". */
fun List<UiText>.joinedBy(separator: String = " · "): UiText = UiText.Joined(this, separator)

@Composable
fun UiText.resolve(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Of -> stringResource(res, *args.map { if (it is UiText) it.resolve() else it }.toTypedArray())
    is UiText.Counted -> pluralStringResource(res, count, count)
    is UiText.Joined -> parts.map { it.resolve() }.filter { it.isNotEmpty() }.joinToString(separator)
    is UiText.Number -> text.replace(".", stringResource(Res.string.decimal_point))
    is UiText.OneOf -> stringArrayResource(res).let { it.getOrElse(seed.mod(it.size.coerceAtLeast(1))) { "" } }
    is UiText.NoBreak -> text.resolve().replace(' ', NBSP)
}

/** The same words away from a screen, for a notification. */
suspend fun UiText.load(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Of -> getString(res, *args.map { if (it is UiText) it.load() else it }.toTypedArray())
    is UiText.Counted -> getPluralString(res, count, count)
    is UiText.Joined -> parts.map { it.load() }.filter { it.isNotEmpty() }.joinToString(separator)
    is UiText.Number -> text.replace(".", getString(Res.string.decimal_point))
    is UiText.OneOf -> getStringArray(res).let { it[seed.mod(it.size)] }
    is UiText.NoBreak -> text.load().replace(' ', NBSP)
}

private const val NBSP = ' '
