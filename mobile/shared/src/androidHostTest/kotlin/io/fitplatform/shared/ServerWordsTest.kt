package io.fitplatform.shared

import io.fitplatform.contracts.validation.Validation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The lists in files/server-words: each English sentence is one the server or the app still writes, in every language. */
class ServerWordsTest {
    private val lists = File("src/commonMain/composeResources/files/server-words").listFiles()!!.associate { f ->
        f.nameWithoutExtension to f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore(" = ") to it.substringAfter(" = ") }
    }
    private val german = ServerWords(File("src/commonMain/composeResources/files/server-words/de.txt").readText())

    private fun parts(text: String) = Regex("\\{\\d}").findAll(text).map { it.value }.toSet()

    @Test
    fun everyLanguageHasTheSameSentences() {
        assertEquals(setOf("de", "sq"), lists.keys)
        val english = lists.values.first().map { it.first }
        assertEquals(english.distinct(), english)
        for ((language, list) in lists) {
            assertEquals(english, list.map { it.first }, language)
            for ((theirs, ours) in list) {
                assertTrue(ours.isNotBlank() && !ours.endsWith(".") && parts(theirs).containsAll(parts(ours)), "$language: $theirs")
            }
        }
    }

    @Test
    fun theyAreStillWhatTheServerSays() {
        val code = listOf("../../backend/src/main/kotlin", "../../shared-contracts/src/commonMain/kotlin", "../data/src/commonMain/kotlin", "../domain/src/commonMain/kotlin")
            .flatMap { File(it).walk().filter { f -> f.extension == "kt" } }.joinToString("\n") { it.readText() }
        val gone = lists.values.first().map { it.first }.filterNot { sentence ->
            sentence.split(Regex("\\{\\d}|[;:] |\\. |[()]")).map(String::trim).filter { ' ' in it }.all { it in code }
        }
        assertEquals(emptyList(), gone)
    }

    @Test
    fun aSentenceIsFoundWithItsNumbersAndItsFullStop() {
        assertEquals("Nimm mindestens 8 Zeichen", german.of("Use at least 8 characters"))
        assertEquals("Zu viele Versuche. Warte zehn Minuten.", german.of("Too many tries. Wait ten minutes."))
        assertEquals("Gib einen Wert zwischen 50 und 260 cm ein", german.of("Enter a value between 50 and 260 cm"))
        assertEquals("Dieser Plan braucht mindestens 8 Wochen; es wären 5", german.of("A half marathon plan needs at least 8 weeks; this one would have 5"))
        assertEquals("Nur ein Entwurf lässt sich annehmen.", german.of("Only a draft can be approved; this plan is ACTIVE."))
        val two = "3 activities without heart rate count as 0. Fitness starts low here: there is little history before these weeks."
        assertEquals("3 Aktivitäten ohne Herzfrequenz zählen als 0. Die Fitness beginnt hier niedrig: vor diesen Wochen gibt es wenig Daten.", german.of(two))
        for (other in listOf("Something new. Nobody translated it.", "", "\$1.")) assertEquals(other, german.of(other))
    }

    @Test
    fun whatIsWrongWithSigningUpIsKnown() {
        val wrong = Validation.email("") + Validation.email("x") + Validation.username("?") + Validation.newPassword("x") + Validation.newPassword("x".repeat(200)) +
            Validation.newPassword(" ".repeat(9)) + Validation.phone("x") + Validation.displayName("") + Validation.displayName("x".repeat(99)) + Validation.emailCode("1", "code")
        assertEquals(10, wrong.size)
        for (e in wrong) assertTrue(german.of(e.message) != e.message, e.message)
    }
}
