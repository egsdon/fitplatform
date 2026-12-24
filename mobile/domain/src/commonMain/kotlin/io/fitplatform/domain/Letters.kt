package io.fitplatform.domain

import io.fitplatform.contracts.api.journey.LetterDto

/** The letter a runner writes to themselves for race day. */
interface LetterRepository {
    /** The letter of a plan, without its words until race day; null when there is none. */
    suspend fun letter(planId: String): Outcome<LetterDto?>

    suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?>
}
