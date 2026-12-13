package io.fitplatform.backend.sync

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.sync.SyncChangeDto
import io.fitplatform.contracts.api.sync.SyncChangesDto
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Delta feed for the mobile cache. Activities only for now; other entity types join as they get cached. */
@RestController
class SyncController(private val activities: ActivityRepository) {

    @GetMapping(ApiPaths.SYNC_CHANGES)
    fun changes(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false, defaultValue = "0") since: Long,
        @RequestParam(required = false, defaultValue = "500") limit: Int,
    ): SyncChangesDto {
        val errors = buildList {
            if (since < 0) add(FieldError("since", "OUT_OF_RANGE", "Use 0 or a nextSince value from an earlier response."))
            if (limit !in 1..MAX_LIMIT) add(FieldError("limit", "OUT_OF_RANGE", "Use 1 to $MAX_LIMIT."))
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)

        val rows = activities.changesSince(jwt.userId(), since, limit + 1)
        val page = rows.take(limit)
        return SyncChangesDto(
            changes = page.map {
                SyncChangeDto(
                    entityType = SyncEntityType.ACTIVITY,
                    id = it.id.toString(),
                    op = if (it.deleted) SyncOp.DELETE else SyncOp.UPSERT,
                    activity = it.summary,
                )
            },
            nextSince = page.lastOrNull()?.seq ?: since,
            hasMore = rows.size > limit,
        )
    }

    /** Public so the OpenAPI document can state the limit. */
    companion object {
        const val MAX_LIMIT = 1000
    }
}
