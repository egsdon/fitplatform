package io.fitplatform.shared

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * The app's text files (src/commonMain/composeResources): each translation, values-<code>/strings.xml, names
 * only strings the English file has, with the same placeholders, so a translated line can't show "%1$s" or lose
 * a number. A `<plurals>` may have other forms than English (one, few, many...), so each form may use only
 * placeholders the English forms use. Runs on the JVM because it reads the files themselves.
 */
class TranslationsTest {
    private val dir = File("src/commonMain/composeResources")
    private val english = strings(File(dir, "values/strings.xml"))
    private val englishPlurals = plurals(File(dir, "values/strings.xml"))

    @Test
    fun theEnglishFileHasTheText() {
        assertTrue(english.isNotEmpty(), "No strings in ${File(dir, "values/strings.xml").absolutePath}")
    }

    @Test
    fun translationsUseTheEnglishNamesAndPlaceholders() {
        val problems = translations().flatMap { file ->
            val language = file.parentFile.name
            strings(file).mapNotNull { (name, text) ->
                val base = english[name]
                when {
                    base == null -> "$language: \"$name\" is not in values/strings.xml"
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
        val problems = translations().flatMap { file ->
            val language = file.parentFile.name
            plurals(file).flatMap { (name, forms) ->
                val base = englishPlurals[name]
                if (base == null) {
                    listOf("$language: plurals \"$name\" is not in values/strings.xml")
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

    private fun translations() = dir.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }.orEmpty()
        .map { File(it, "strings.xml") }.filter { it.exists() }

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
