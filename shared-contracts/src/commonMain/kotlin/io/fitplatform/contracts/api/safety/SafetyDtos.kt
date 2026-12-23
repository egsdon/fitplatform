package io.fitplatform.contracts.api.safety

import kotlinx.serialization.Serializable

enum class ReportReason { RUDE, SPAM, FAKE, OTHER }

/** `POST /safety/reports`: tells the people who run the server about someone, or about what they wrote ([comment]). */
@Serializable
data class ReportRequest(val person: String, val comment: String? = null, val reason: ReportReason)

/** Someone you blocked: neither of you sees the other, and you can't become friends. */
@Serializable
data class BlockedDto(val id: String, val name: String)

/** `POST /safety/blocks`. */
@Serializable
data class BlockRequest(val person: String)
