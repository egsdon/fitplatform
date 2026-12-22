package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.shared.progress.Vo2maxLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class Vo2maxLevelTest {
    @Test
    fun levelsStartWhereGarminsTableSays() {
        val men = listOf(41.6, 41.7, 45.4, 51.1, 55.3, 55.4).map { Vo2maxLevel.of(it, 25, Sex.MALE) }
        assertEquals(listOf(Vo2maxLevel.POOR, Vo2maxLevel.FAIR, Vo2maxLevel.GOOD, Vo2maxLevel.EXCELLENT, Vo2maxLevel.EXCELLENT, Vo2maxLevel.SUPERIOR), men)
        assertEquals(Vo2maxLevel.SUPERIOR, Vo2maxLevel.of(50.0, 29, Sex.FEMALE))
        // The same number counts for more with age.
        assertEquals(listOf(Vo2maxLevel.GOOD, Vo2maxLevel.EXCELLENT, Vo2maxLevel.SUPERIOR), listOf(29, 39, 59).map { Vo2maxLevel.of(49.0, it, Sex.MALE) })
    }

    @Test
    fun noLevelWithoutARowInTheTable() {
        assertNull(Vo2maxLevel.of(50.0, 19, Sex.MALE))
        assertNull(Vo2maxLevel.of(50.0, 80, Sex.MALE))
        assertNull(Vo2maxLevel.of(50.0, 30, Sex.UNSPECIFIED))
    }
}
