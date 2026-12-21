package io.fitplatform.domain

import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto

/** Running shoes. Each change answers with the whole list as it now is, which is also saved for offline. */
interface ShoeRepository {
    /** As saved on this phone the last time it was read, or null. */
    suspend fun cached(): List<ShoeDto>?

    suspend fun refresh(): Outcome<List<ShoeDto>>

    suspend fun add(name: String, startDistanceM: Double): Outcome<List<ShoeDto>>

    suspend fun change(id: String, change: ShoeChangeRequest): Outcome<List<ShoeDto>>

    suspend fun delete(id: String): Outcome<List<ShoeDto>>

    /** The shoe a run was done in, or none ([shoeId] null). The run's saved detail follows. */
    suspend fun setOnActivity(activityId: String, shoeId: String?): Outcome<ActivityShoeDto?>
}
