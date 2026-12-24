package io.fitplatform.shared

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.fitplatform.domain.HourSettings

/** How the phone itself writes the time of day. */
fun interface PhoneHours {
    fun twentyFour(): Boolean
}

/** Writes the time of day, everywhere in the app and its notifications: "18:30" or "6:30 PM". */
object Hours {
    /** A page that shows a time is drawn again when it changes. */
    var twentyFour by mutableStateOf(true)
        private set
    private var settings: HourSettings? = null

    /** At the app's start: as picked, or else the phone's way. */
    fun start(settings: HourSettings, phone: PhoneHours?) {
        this.settings = settings
        twentyFour = settings.twentyFour ?: phone?.twentyFour() ?: true
    }

    fun pick(twentyFour: Boolean) {
        settings?.twentyFour = twentyFour
        this.twentyFour = twentyFour
    }

    /** "07:05" or "7:05 AM". */
    fun time(hour: Int, minute: Int): String {
        val two = minute.toString().padStart(2, '0')
        return if (twentyFour) "${hour.toString().padStart(2, '0')}:$two" else "${ofTwelve(hour)}:$two ${half(hour)}"
    }

    /** "13:00" or "1 PM". */
    fun full(hour: Int): String = if (twentyFour) time(hour, 0) else "${ofTwelve(hour)} ${half(hour)}"

    /** Under a chart: "13" or "1 PM". */
    fun short(hour: Int): String = if (twentyFour) "$hour" else full(hour)

    /** Midnight and noon are 12. */
    fun ofTwelve(hour: Int): Int = (hour + 11) % 12 + 1

    fun half(hour: Int): String = if (hour < 12) AM else PM

    const val AM = "AM"
    const val PM = "PM"
}
