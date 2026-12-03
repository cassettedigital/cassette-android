package com.cappielloantonio.tempo.util

import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.cappielloantonio.tempo.R
import java.util.WeakHashMap

/**
 * A record's name on its own page (album, playlist, mix, artist): E-record-head, the founder's
 * pick on 2026-11-24 ("B. Grows up") and their 2026-11-27 amendment ("No matter how long an album
 * name is, we should always print it in full"), as the iPhone's heads draw it.
 *
 * On the artist head the name sits on the foot of a room three of its lines tall, so what's under it
 * stays in one place and extra lines climb ([fit]). The album, playlist and mix heads draw the website's
 * stacked title instead, fitted big and holding no room ([stacked], the navigator's call on 2026-12-02:
 * the room left a hole under the cover for every short name). Either way a name that needs more than
 * three lines steps down to the section heading's size (the kit's shout), its floor, and wraps for every
 * line it needs: never an ellipsis on a record's own page. Shelves and grids still cut a long name to
 * their lines.
 */
object CassetteRecordName {
    /** Each name view's own size from its style, before any step down. */
    private val baseSizes = WeakHashMap<TextView, Float>()
    /** Each stacked name's own gap under the cover, from its layout, before the drop comes off it. */
    private val baseGaps = WeakHashMap<TextView, Int>()

    /** The stacked title's lines before it steps down (tokens.json hold.stackedLines). */
    private const val STACKED_LINES = 3

    /**
     * The website's stacked title size, in dp, for `name` in a column `width` dp wide (album.module.css `.title`
     * below 760, with shape.ts `titleFit`): clamp(36, the longest word's and the length's fit, the length's cap
     * x 0.6 and never past 76). Lengths count as the website's do. The iPhone's RecordName.stackedSize is the same.
     */
    @JvmStatic
    fun stackedSize(name: String, width: Float): Float {
        val longest = name.split(Regex("\\s+")).maxOfOrNull { it.length } ?: 0
        val word = maxOf(4, longest).toFloat()
        val length = maxOf(1, name.length).toFloat()
        val cap = if (length <= 12) 132f else if (length <= 24) 104f else if (length <= 40) 76f else 56f
        val fitted = minOf(width / (word * 0.5f), width * 3.6f / length)
        return maxOf(36f, minOf(fitted, minOf(cap * 0.6f, 76f)))
    }

    /**
     * The album, playlist and mix heads' name, the website's stacked title (the founder, 2026-11-17: once it
     * stacks, the whole top is centred; and 2026-12-02, "I kinda liked the dramatic header"): as big as its
     * longest word and its length allow, ExtraBold capitals tracked -0.012em on lines 0.86 of its size apart,
     * centred and balanced. Past three lines it steps down to the shout on lines 0.92 apart and wraps for every
     * line it needs. Nothing is held for it: the name meets the cover and a long one pushes the songs down.
     *
     * Android sets a line's capitals lower than CSS does in the same box (its first line starts at the face's
     * ascent, its last ends at the descent), by half the face's height less the line. The name's margins take
     * that drop back, above and below, so it sits the website's gap under the cover and the line under it sits
     * the website's gap under its box.
     */
    @JvmStatic
    fun stacked(view: TextView, name: CharSequence?) {
        val text = name ?: ""
        view.text = text
        view.contentDescription = text
        view.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        view.maxLines = Int.MAX_VALUE
        view.ellipsize = null
        view.minHeight = 0
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams
        val gap = baseGaps.getOrPut(view) { params?.topMargin ?: 0 }
        if (view.width > 0) applyStacked(view, text, gap) else view.post { applyStacked(view, text, gap) }
    }

    private fun applyStacked(view: TextView, text: CharSequence, gap: Int) {
        val width = view.width - view.totalPaddingLeft - view.totalPaddingRight
        if (width <= 0) return
        val res = view.resources
        val density = res.displayMetrics.density
        val shown = view.transformationMethod?.getTransformation(text, view) ?: text
        var size = stackedSize(shown.toString(), width / density) * density
        var tracking = -0.012f
        var line = 0.86f
        if (lines(view, shown, size, tracking, line, width) > STACKED_LINES) {
            // the floor: the section heading's size and tracking, lines 0.92 apart (the website's --t-head-small-page)
            size = res.getDimension(R.dimen.kit_type_shout)
            tracking = ResourcesCompat.getFloat(res, R.dimen.kit_type_shout_tracking)
            line = 0.92f
        }
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        view.letterSpacing = tracking
        val face = view.paint.getFontMetricsInt(null)
        val pitch = Math.round(line * size)
        view.setLineSpacing((pitch - face).toFloat(), 1f)
        val drop = maxOf(0, (face - pitch) / 2)
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            if (it.topMargin != gap - drop || it.bottomMargin != -drop) {
                it.topMargin = gap - drop
                it.bottomMargin = -drop
                view.layoutParams = it
            }
        }
    }

    /** The lines `text` takes at `size` with this tracking and line pitch, balanced, in this view's paint. */
    private fun lines(view: TextView, text: CharSequence, size: Float, tracking: Float, line: Float, width: Int): Int {
        val paint = TextPaint(view.paint).apply {
            textSize = size
            letterSpacing = tracking
        }
        val face = paint.getFontMetricsInt(null)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing((Math.round(line * size) - face).toFloat(), 1f)
            .setIncludePad(false)
            .setBreakStrategy(view.breakStrategy)
            .build()
            .lineCount
    }

    @JvmStatic
    fun fit(view: TextView, name: CharSequence?) {
        val text = name ?: ""
        view.text = text
        view.contentDescription = text
        view.gravity = Gravity.BOTTOM or Gravity.START
        // every line it needs, from the first frame
        view.maxLines = Int.MAX_VALUE
        view.ellipsize = null
        val base = baseSizes.getOrPut(view) { view.textSize }
        if (view.width > 0) apply(view, text, base) else view.post { apply(view, text, base) }
    }

    private fun apply(view: TextView, text: CharSequence, base: Float) {
        val width = view.width - view.totalPaddingLeft - view.totalPaddingRight
        if (width <= 0) return
        val shown = view.transformationMethod?.getTransformation(text, view) ?: text
        val room = height(view, "A\nA\nA", base, width)
        val fits = height(view, shown, base, width) <= room + 1
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (fits) base else view.resources.getDimension(R.dimen.kit_type_shout))
        // the room is a floor, not a box: the view measures its own lines, so a name that needs more
        // grows the head and is never cut, whatever this measure missed
        view.minHeight = room + view.paddingTop + view.paddingBottom
        val params = view.layoutParams
        if (params != null && params.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            view.layoutParams = params
        }
    }

    /** The height `text` takes at `size` in this view's own paint, spacing and breaking. */
    private fun height(view: TextView, text: CharSequence, size: Float, width: Int): Int {
        val paint = TextPaint(view.paint).apply { textSize = size }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(view.lineSpacingExtra, view.lineSpacingMultiplier)
            .setIncludePad(view.includeFontPadding)
            .setBreakStrategy(view.breakStrategy)
            .build()
            .height
    }
}
