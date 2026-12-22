package io.fitplatform.shared

/**
 * What a [UiText] says in English, from the app's English text files (EnglishStrings, made from them by the build),
 * so tests can check text word for word on Android and iOS alike. Formats as Compose resources do: `%1$s` and `%1$d`
 * take the arguments by number; a plural takes "one" for 1 and "other" otherwise, as English does.
 */
fun UiText.english(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Of -> format(english(res.key), args.map { if (it is UiText) it.english() else it.toString() })
    is UiText.Counted -> {
        val forms = EnglishStrings.plurals[res.key] ?: error("No English plurals named \"${res.key}\"")
        format(forms[if (count == 1) "one" else "other"] ?: forms.getValue("other"), listOf(count.toString()))
    }
    is UiText.Joined -> parts.map { it.english() }.filter { it.isNotEmpty() }.joinToString(separator)
    is UiText.Number -> text.replace(".", english("decimal_point"))
    is UiText.OneOf -> EnglishStrings.arrays.getValue(res.key).let { it[seed.mod(it.size)] }
    is UiText.NoBreak -> text.english().replace(' ', '\u00A0')
}

private fun english(name: String): String = EnglishStrings.strings[name] ?: error("No English string named \"$name\"")

private val PLACEHOLDER = Regex("""%(\d+)\$[ds]""")

private fun format(template: String, args: List<String>): String =
    PLACEHOLDER.replace(template) { args[it.groupValues[1].toInt() - 1] }
