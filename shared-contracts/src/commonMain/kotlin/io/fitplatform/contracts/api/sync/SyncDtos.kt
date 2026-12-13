package io.fitplatform.contracts.api.sync

import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import kotlinx.serialization.Serializable

@Serializable
enum class SyncEntityType { ACTIVITY }

@Serializable
enum class SyncOp { UPSERT, DELETE }

/** One change to apply to the local cache. For [SyncOp.UPSERT] the entity's field for its type is set. */
@Serializable
data class SyncChangeDto(
    val entityType: SyncEntityType,
    val id: String,
    val op: SyncOp,
    val activity: ActivitySummaryDto? = null,
)

/**
 * `GET /sync/changes?since=<nextSince from last time>&limit=`: changes in the order they happened.
 * Start with `since=0`; keep asking with [nextSince] while [hasMore] is true.
 */
@Serializable
data class SyncChangesDto(
    val changes: List<SyncChangeDto>,
    val nextSince: Long,
    val hasMore: Boolean,
)
