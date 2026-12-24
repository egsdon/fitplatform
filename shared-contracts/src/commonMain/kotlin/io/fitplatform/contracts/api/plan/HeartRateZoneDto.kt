package io.fitplatform.contracts.api.plan

import kotlinx.serialization.Serializable

@Serializable
data class HeartRateZoneDto(val zone: Int, val minBpm: Int, val maxBpm: Int)
