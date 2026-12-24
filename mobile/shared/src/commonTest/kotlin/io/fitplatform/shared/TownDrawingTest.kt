package io.fitplatform.shared

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.streets.StreetOwnerDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.shared.town.StreetLine
import io.fitplatform.shared.town.TiltedFrame
import io.fitplatform.shared.town.TownDrawing
import io.fitplatform.shared.town.TownShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TownDrawingTest {
    private val frame = TiltedFrame(DpSize(360.dp, 300.dp), 45.0, 20.0, TiltedFrame.ZOOM, 0.0)
    private fun drawn(vararg line: StreetLine) = TownDrawing.onScreen(line.toList(), frame)

    @Test
    fun a_street_in_view_is_drawn_where_the_frame_puts_it() {
        val line = listOf(45.0 to 20.0, 45.0005 to 20.0005, 45.001 to 20.0005)
        assertEquals(listOf(line.map { frame.at(it) }), drawn(line))
    }

    @Test
    fun streets_out_of_view_are_left_out() {
        assertEquals(emptyList(), drawn(listOf(45.5 to 20.0, 45.5 to 20.1)))
        // Far beside it, though no farther away than the picture reaches.
        assertEquals(emptyList(), drawn(listOf(45.0 to 20.2, 45.001 to 20.2)))
    }

    @Test
    fun a_street_that_passes_the_camera_ends_there() {
        // From the picture's middle to far behind the camera and back again elsewhere.
        val parts = drawn(listOf(45.0 to 20.0, 44.9995 to 20.0, 44.9 to 20.0, 44.9995 to 20.001, 45.0 to 20.001))
        assertEquals(2, parts.size)
        assertTrue(parts.all { it.size == 2 }, "$parts")
    }

    @Test
    fun a_long_piece_across_the_picture_is_kept_though_both_its_ends_are_outside() {
        assertEquals(1, drawn(listOf(45.0 to 19.95, 45.0 to 20.05)).size)
    }

    @Test
    fun the_others_names_stand_on_a_street_of_theirs_that_is_in_view() {
        val near = "_atqG_gayB?o}@"
        fun town(vararg held: String) = TownStreetsDto(StreetsStatus.READY, "Town", territory = TerritoryDto(others = listOf(StreetOwnerDto("Ana", 500, held.toList(), slot = 2))))
        val spot = assertNotNull(TownDrawing.of(TownShape.of(town(near))!!, frame).others.single().spot)
        assertTrue(spot.x in 0f..360f && spot.y in 0f..300f, "$spot")
        assertEquals(emptyList(), TownDrawing.of(TownShape.of(town())!!, frame).others)
    }
}
