package io.fitplatform.designsystem

/**
 * Tells a text field's own edits, echoed back through a ViewModel, apart from real external
 * changes (e.g. a form reset). Without it, a lagging echo of "ab" arriving after the user has
 * typed "abc" would overwrite the field and drop keystrokes.
 */
class EchoTracker {
    private val pending = ArrayDeque<String>()

    /** Record text the field reported to its owner. */
    fun sent(text: String) {
        pending.addLast(text)
        while (pending.size > MAX_PENDING) pending.removeFirst()
    }

    /**
     * Returns true when [value] from the owner should replace the field's [current] text.
     * Echoes of earlier edits (and anything older than them) are consumed and ignored.
     */
    fun isExternalChange(value: String, current: String): Boolean {
        val index = pending.indexOf(value)
        if (index >= 0) {
            repeat(index + 1) { pending.removeFirst() }
            return false
        }
        return value != current
    }

    private companion object {
        const val MAX_PENDING = 64
    }
}
