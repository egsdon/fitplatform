package io.fitplatform.shared

import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.auth.AllowBook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AllowTest {
    private class Kept : ReminderSettings {
        var asked = false
        var followers = false
        var news = RunNewsSettings()
        override fun read(): MorningReminder = error("unused")
        override fun save(reminder: MorningReminder) = error("unused")
        override fun readNews() = news
        override fun saveNews(news: RunNewsSettings) { this.news = news }
        override fun followsAsked() = followers
        override fun askFollows(asked: Boolean) { followers = asked }
        override fun allowAsked() = asked
        override fun setAllowAsked(asked: Boolean) { this.asked = asked }
    }

    @Test
    fun `a phone is asked once and also when the app is closed before the answer`() {
        val kept = Kept()
        val book = AllowBook(kept)
        assertTrue(book.due.value)
        book.asking()
        assertTrue(book.due.value, "the page stays until the phone has asked")
        assertFalse(AllowBook(kept).due.value)
        book.done(notes = true)
        assertFalse(book.due.value)
        assertEquals(true to true, kept.followers to kept.news.follows, "the notes about followers don't ask a second time")
    }

    @Test
    fun `without notifications the note about followers is off`() {
        val kept = Kept()
        AllowBook(kept).done(notes = false)
        assertEquals(true to false, kept.followers to kept.news.follows)
    }

    @Test
    fun `where runs are recorded already nothing is asked`() {
        val kept = Kept()
        val book = AllowBook(kept)
        book.skip()
        assertFalse(book.due.value || AllowBook(kept).due.value)
        assertFalse(kept.followers)
    }
}
