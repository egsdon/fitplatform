package io.fitplatform.domain

/** How the time of day is written, kept on the phone. */
interface HourSettings {
    /** 18:30 rather than 6:30 PM; null until it was picked, and then the phone's own way counts. */
    var twentyFour: Boolean?

    /** The country the time zone was picked for, in two letters; null until then, and the phone's own counts. */
    var zoneCountry: String?
}
