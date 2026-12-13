package io.fitplatform.backend.activity

import java.util.UUID

/** Published once an imported activity is stored, so other parts can react (matching it to a planned workout). */
data class ActivityImported(val userId: UUID, val activityId: UUID)

/** Published once an activity is deleted. */
data class ActivityDeleted(val userId: UUID, val activityId: UUID)
