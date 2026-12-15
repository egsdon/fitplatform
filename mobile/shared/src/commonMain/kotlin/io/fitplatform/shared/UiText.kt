package io.fitplatform.shared

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Text a ViewModel hands its screen. A string from strings.xml stays a reference with its arguments until the screen
 * draws it, so it shows in the phone's language; text that comes finished, such as an error from the server, is
 * [Plain]. Values compare by content, so tests can check which message a ViewModel chose.
 */
sealed interface UiText {
    data class Plain(val text: String) : UiText

    /** [args] may be [UiText] themselves; they are resolved first. */
    data class Of(val res: StringResource, val args: List<Any> = emptyList()) : UiText

    /** One of a `<plurals>`, chosen by [count]; its text gets [count] as `%1$d`. */
    data class Counted(val res: PluralStringResource, val count: Int) : UiText

    /** Sentences shown together, in order. */
    data class Joined(val parts: List<UiText>, val separator: String = " ") : UiText
}

fun uiText(res: StringResource, vararg args: Any): UiText = UiText.Of(res, args.toList())

@Composable
fun UiText.resolve(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Of -> stringResource(res, *args.map { if (it is UiText) it.resolve() else it }.toTypedArray())
    is UiText.Counted -> pluralStringResource(res, count, count)
    is UiText.Joined -> parts.map { it.resolve() }.joinToString(separator)
}
