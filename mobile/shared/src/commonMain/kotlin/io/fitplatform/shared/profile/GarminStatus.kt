package io.fitplatform.shared.profile

import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.domain.inYourLanguage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.garmin_arrive
import io.fitplatform.shared.resources.garmin_checked
import io.fitplatform.shared.resources.garmin_last_checked
import io.fitplatform.shared.resources.garmin_not_configured
import io.fitplatform.shared.resources.garmin_nothing_syncs_yet
import io.fitplatform.shared.resources.home_garmin_not_connected
import io.fitplatform.shared.resources.home_garmin_reconnect
import io.fitplatform.shared.resources.home_garmin_unknown
import io.fitplatform.shared.uiText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** What the app says about Garmin's connection, on Home and on Profile. */
object GarminStatus {
    /** Home's line; null is a status that isn't known, as when offline. */
    fun home(garmin: IntegrationDto?, zone: TimeZone, today: LocalDate): UiText = when {
        garmin == null -> uiText(Res.string.home_garmin_unknown)
        !garmin.configured -> uiText(if (garmin.takesKey) Res.string.home_garmin_not_connected else Res.string.garmin_not_configured)
        else -> when (garmin.status) {
            IntegrationStatus.NOT_CONNECTED -> uiText(Res.string.home_garmin_not_connected)
            IntegrationStatus.NEEDS_REAUTH, IntegrationStatus.REVOKED_BY_USER -> uiText(Res.string.home_garmin_reconnect)
            IntegrationStatus.CONNECTED -> syncing(garmin, zone, today)
        }
    }

    /** While connected, in a few words: when Garmin last answered, or what is wrong. */
    fun short(garmin: IntegrationDto, zone: TimeZone, today: LocalDate): UiText {
        if (!garmin.capabilities.activityImport) return uiText(Res.string.garmin_nothing_syncs_yet)
        garmin.lastError?.let { return UiText.Plain(it.inYourLanguage()) }
        return garmin.lastSuccessfulSyncAt?.let { uiText(Res.string.garmin_checked, ActivityFormat.startWords(it, utcOffsetS = null, fallbackZone = zone, today = today)) }
            ?: uiText(Res.string.garmin_arrive)
    }

    /** Whether Today should speak of it: it is linked, and not simply working. Never a nudge to link it. */
    fun needsAttention(garmin: IntegrationDto?): Boolean =
        garmin != null && garmin.configured && (garmin.status != IntegrationStatus.CONNECTED || garmin.lastError != null)

    /** While connected: what arrives, when Garmin last answered, and what is wrong if anything is. */
    fun syncing(garmin: IntegrationDto, zone: TimeZone, today: LocalDate): UiText {
        if (!garmin.capabilities.activityImport) return uiText(Res.string.garmin_nothing_syncs_yet)
        return UiText.Joined(
            listOfNotNull(
                garmin.lastError?.let { UiText.Plain(it.inYourLanguage()) } ?: uiText(Res.string.garmin_arrive),
                garmin.lastSuccessfulSyncAt?.let {
                    uiText(Res.string.garmin_last_checked, ActivityFormat.startLabel(it, utcOffsetS = null, fallbackZone = zone, today = today))
                },
            ),
        )
    }
}
