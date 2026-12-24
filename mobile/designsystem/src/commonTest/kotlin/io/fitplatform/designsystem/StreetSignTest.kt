package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

class StreetSignTest {
    @Test
    fun onlyALooseSignHangsCrooked() {
        assertEquals(7f, tilt(SignState.Loose))
        for (s in listOf(SignState.Yours, SignState.Nobody, SignState.Theirs(TownColors.Others[0]))) assertEquals(0f, tilt(s), "$s")
    }
}
