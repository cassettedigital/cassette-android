package com.cappielloantonio.tempo.util

import android.content.Context
import android.widget.TextView
import com.cappielloantonio.tempo.R

/**
 * The section heading made in code, the same part as every heading in a layout (`Cassette.SectionHead`: the
 * shout on the kit's heading room, 28 over, 12 under, 20 from each side; AND-04, design wave 6 stop 5).
 */
object CassetteSectionHead {
    @JvmStatic
    fun make(context: Context): TextView = TextView(context, null, 0, R.style.Cassette_SectionHead)

    /**
     * A heading inside a list that already keeps the page's edge (its own side padding): the kit's room over
     * and under, and only `side` pixels from each side.
     */
    @JvmStatic
    fun inList(context: Context, side: Int): TextView = make(context).apply {
        setPaddingRelative(side, paddingTop, side, paddingBottom)
    }
}
