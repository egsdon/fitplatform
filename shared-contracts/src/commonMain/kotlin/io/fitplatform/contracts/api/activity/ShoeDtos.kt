package io.fitplatform.contracts.api.activity

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** A pair of running shoes and how far it has gone. */
@Serializable
data class ShoeDto(
    val id: String,
    val name: String,
    /** What it had run before it was added, as set. */
    val startDistanceM: Double = 0.0,
    /** [startDistanceM] plus every run done in it. */
    val distanceM: Double,
    val runs: Int = 0,
    /** New runs get this shoe. One at most. */
    val isDefault: Boolean = false,
    val retired: Boolean = false,
    val addedOn: LocalDate,
)

/** In use first (the default before the others), then retired; each oldest first. */
@Serializable
data class ShoesDto(val shoes: List<ShoeDto>)

@Serializable
data class NewShoeRequest(val name: String, val startDistanceM: Double = 0.0)

/** Only what is set changes. `isDefault` can only be set true: another shoe made default, or none, unsets it. */
@Serializable
data class ShoeChangeRequest(
    val name: String? = null,
    val startDistanceM: Double? = null,
    val isDefault: Boolean? = null,
    val retired: Boolean? = null,
)

/** The shoe a run was done in, or none. */
@Serializable
data class ActivityShoeDto(val shoeId: String? = null, val name: String? = null)
