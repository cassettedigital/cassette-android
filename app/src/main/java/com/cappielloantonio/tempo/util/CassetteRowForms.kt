package com.cappielloantonio.tempo.util

import kotlin.math.roundToInt

/**
 * The key row's sums for its transport form (round 7b), the kit's `ActionRow form="transport"`
 * (`justify-content: space-evenly`), kept apart from the view so a test can read them.
 */
object CassetteRowForms {

    /**
     * Where each slot starts in a row `room` wide: the room left over shared evenly before, between and after the
     * slots. A row of slots as wide on the left of the middle one as on its right (Previous 56, Play 78, Next 56)
     * keeps the middle one centred whatever the slots hold, so Play never moves when a key leaves its slot empty.
     * Slots wider than the row together (a podcast's five at 318dp) sit side by side, centred on the row, so Play
     * still holds the middle and the end slots reach into the row's margins.
     */
    @JvmStatic
    fun evenly(room: Int, widths: List<Int>): List<Int> {
        val free = room - widths.sum()
        val gap = free.coerceAtLeast(0).toFloat() / (widths.size + 1)
        var x = if (free < 0) free / 2f else 0f
        return widths.map { w ->
            x += gap
            val left = x.roundToInt()
            x += w
            left
        }
    }
}
