package io.fitplatform.shared

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * The app's text files (src/commonMain/composeResources): each translation, values-<code>/strings.xml, names
 * only strings the English file has, with the same placeholders, so a translated line can't show "%1$s" or lose
 * a number. Runs on the JVM because it reads the files themselves.
 */
class TranslationsTest {
    private val dir = File("src/commonMain/composeResources")
    private val english = strings(File(dir, "values/strings.xml"))

    @Test
    fun theEnglishFileHasTheText() {
        assertTrue(english.isNotEmpty(), "No strings in ${File(dir, "values/strings.xml").absolutePath}")
    }

    @Test
    fun translationsUseTheEnglishNamesAndPlaceholders() {
        val translations = dir.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }.orEmpty()
            .map { File(it, "strings.xml") }.filter { it.exists() }
        val problems = translations.flatMap { file ->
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

    private fun strings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val e = nodes.item(i) as Element
            e.getAttribute("name") to e.textContent
        }
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[sd]""").findAll(text).map { it.value }.toSortedSet()
}
