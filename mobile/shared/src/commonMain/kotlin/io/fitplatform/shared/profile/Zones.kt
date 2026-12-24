package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.intl.Locale
import io.fitplatform.domain.HourSettings
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.zone_central_europe
import io.fitplatform.shared.resources.zone_kosovo
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform

/** The country the phone is in, in two letters, as far as it knows. */
fun interface PhoneCountry {
    fun code(): String?
}

/** One to pick: what it is called, its [id], and the country it is picked for where two share an id. */
internal data class Zone(val name: String, val id: String, val country: String? = null)

/**
 * What a time zone is called: "America/New_York" is "New York". Kosovo has none of its own. Phones there have the one
 * named after Belgrade, so it goes by [country], picked here or else the phone's own, and by neither where none is known.
 */
internal class Zones(private val country: String?, language: String?, private val kosovo: String, private val centralEurope: String) {
    private val inKosovo = country.equals(KOSOVO, ignoreCase = true) || language == "sq" && !country.equals(SERBIA, ignoreCase = true)

    fun name(id: String): String = when {
        id != SHARED -> cityOf(id)
        inKosovo -> kosovo
        country.equals(SERBIA, ignoreCase = true) -> cityOf(id)
        else -> centralEurope
    }

    fun toPick(ids: Collection<String>): List<Zone> = ids.flatMap { id ->
        if (id == SHARED) listOfNotNull(Zone(kosovo, id, KOSOVO), Zone(cityOf(id), id, SERBIA).takeIf { !inKosovo }) else listOf(Zone(cityOf(id), id))
    }.sortedBy { it.name }

    private companion object {
        const val SHARED = "Europe/Belgrade"
        const val KOSOVO = "XK"
        const val SERBIA = "RS"
        fun cityOf(id: String) = id.substringAfterLast('/').replace('_', ' ')
    }
}

/** The country picked with the time zone, kept on the phone. */
internal object ZoneCountry {
    private val settings get() = KoinPlatform.getKoinOrNull()?.getOrNull<HourSettings>()
    private var changed by mutableStateOf(0)
    val code: String? get() = changed.let { settings?.zoneCountry ?: KoinPlatform.getKoinOrNull()?.getOrNull<PhoneCountry>()?.code() }

    fun pick(zone: Zone) {
        settings?.zoneCountry = zone.country ?: return
        changed++
    }
}

@Composable
internal fun rememberZones(): Zones {
    val (country, language) = ZoneCountry.code to Locale.current.language
    val (kosovo, central) = stringResource(Res.string.zone_kosovo) to stringResource(Res.string.zone_central_europe)
    return remember(country, language, kosovo) { Zones(country, language, kosovo, central) }
}
