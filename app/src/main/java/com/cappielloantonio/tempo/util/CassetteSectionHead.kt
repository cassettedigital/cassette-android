package com.cappielloantonio.tempo.util

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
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

    /**
     * A heading with keys at its end (round 7b: UP NEXT and its mode keys), the two siblings in a FrameLayout, the
     * keys at its top end. The keys sit beside the heading's first line, centred on it, and their last glyph ends on
     * the heading's side (`kit_heading_side`, the room inside a key, `glyphInset`, counted in); the heading's words end
     * where the keys begin, so a long album wraps under its own words, never under the keys. The keys' room is set
     * once, before the heading is measured; only their height on the line follows each layout (a translation, which
     * asks for no new layout).
     */
    @JvmStatic
    fun withKeys(head: TextView, keys: View, glyphInset: Int) {
        val side = head.resources.getDimensionPixelSize(R.dimen.kit_heading_side)
        val lp = keys.layoutParams as FrameLayout.LayoutParams
        lp.gravity = Gravity.TOP or Gravity.END
        lp.marginEnd = (side - glyphInset).coerceAtLeast(0)
        keys.layoutParams = lp
        keys.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        head.setPaddingRelative(head.paddingStart, head.paddingTop, lp.marginEnd + keys.measuredWidth, head.paddingBottom)
        val centre = Runnable {
            val line = head.layout
            if (line != null && line.lineCount > 0) {
                val middle = head.top + head.paddingTop + (line.getLineTop(0) + line.getLineBottom(0)) / 2f
                keys.translationY = middle - keys.height / 2f - keys.top
            }
        }
        head.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> head.post(centre) }
        head.post(centre)
    }
}
