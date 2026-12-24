package io.fitplatform.shared

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * The app's text files (src/commonMain/composeResources): the English is the .xml files in values/ (strings.xml for the
 * screens, formats.xml for units, dates and the format objects' words). Each translation, the files in values-<code>/,
 * names only strings the English has, with the same placeholders, so a translated line can't show "%1$s" or lose
 * a number. A `<plurals>` may have other forms than English (one, few, many...), so each form may use only
 * placeholders the English forms use. Runs on the JVM because it reads the files themselves.
 */
class TranslationsTest {
    private val dir = File("src/commonMain/composeResources")
    private val englishFiles = xmlFiles(File(dir, "values"))
    private val english = englishFiles.flatMap { strings(it).toList() }.toMap()
    private val englishPlurals = englishFiles.flatMap { plurals(it).toList() }.toMap()

    @Test
    fun theEnglishFilesHaveTheText() {
        assertTrue(english.isNotEmpty(), "No strings in ${File(dir, "values").absolutePath}")
    }

    /** FitPlatform is only the code's name. */
    @Test
    fun theAppIsCalledStreetholdInEveryLanguage() {
        val files = englishFiles.map { "en" to it } + translations()
        val old = files.flatMap { (language, f) -> (strings(f) + plurals(f).mapValues { it.value.values.joinToString() }).filterValues { "FitPlatform" in it }.keys.map { "$language: $it" } }
        assertTrue(old.isEmpty(), old.joinToString("\n"))
        assertTrue(english["app_name"] == "Streethold")
    }

    @Test
    fun eachNameIsUsedOnce() {
        val names = englishFiles.flatMap { f -> (strings(f).keys + plurals(f).keys).map { it to f.name } }
        val twice = names.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
        assertTrue(twice.isEmpty(), twice.entries.joinToString("\n") { (name, files) -> "\"$name\" is in $files" })
    }

    @Test
    fun translationsUseTheEnglishNamesAndPlaceholders() {
        val problems = translations().flatMap { (language, file) ->
            strings(file).mapNotNull { (name, text) ->
                val base = english[name]
                when {
                    base == null -> "$language: \"$name\" is not in values/"
                    placeholders(text) != placeholders(base) ->
                        "$language: \"$name\" has ${placeholders(text)}, the English has ${placeholders(base)}"
                    else -> null
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun translatedPluralsUseTheEnglishNamesAndPlaceholders() {
        val problems = translations().flatMap { (language, file) ->
            plurals(file).flatMap { (name, forms) ->
                val base = englishPlurals[name]
                if (base == null) {
                    listOf("$language: plurals \"$name\" is not in values/")
                } else {
                    val allowed = base.values.flatMap { placeholders(it) }.toSortedSet()
                    forms.mapNotNull { (quantity, text) ->
                        val extra = placeholders(text) - allowed
                        if (extra.isEmpty()) null
                        else "$language: plurals \"$name\" ($quantity) has $extra, the English has only $allowed"
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    /** Each translation's files, with its folder's name ("values-de"). */
    private fun translations(): List<Pair<String, File>> =
        dir.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }.orEmpty()
            .flatMap { folder -> xmlFiles(folder).map { folder.name to it } }

    private fun xmlFiles(folder: File): List<File> = folder.listFiles { f -> f.extension == "xml" }.orEmpty().sortedBy { it.name }

    private fun elements(file: File, tag: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun strings(file: File): Map<String, String> =
        elements(file, "string").associate { it.getAttribute("name") to it.textContent }

    /** Each `<plurals>` by name: its forms by quantity. */
    private fun plurals(file: File): Map<String, Map<String, String>> = elements(file, "plurals").associate { p ->
        val items = p.getElementsByTagName("item")
        p.getAttribute("name") to (0 until items.length).associate { i ->
            val item = items.item(i) as Element
            item.getAttribute("quantity") to item.textContent
        }
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[sd]""").findAll(text).map { it.value }.toSortedSet()
}
