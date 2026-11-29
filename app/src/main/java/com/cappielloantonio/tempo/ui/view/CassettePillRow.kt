package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.cappielloantonio.tempo.R
import com.google.android.material.button.MaterialButton

/**
 * Two or more keys side by side, on one line: the kit's ActionRow on Android (the iPhone's CassetteKeyRow;
 * AND-06, design wave 6 stop 5). Every record head's keys are one of these (album, playlist, genre, artist,
 * station), so a head never builds its row by hand again.
 *
 * Each key sits at its own width, the kit's key gap apart, never stretched. Short of room, a key gives up its
 * word for its glyph, last key first (Shuffle, then Play; Save, then Tune in), and takes it back when room
 * returns. A key without its word is a circle the key's height, and its word stays its name for TalkBack.
 */
class CassettePillRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Each key's word, kept here so a key that gave it up gets it back. */
    private val words = HashMap<MaterialButton, CharSequence>()
    private val glyphOnly = HashSet<MaterialButton>()
    private val keyHeight = resources.getDimensionPixelSize(R.dimen.kit_key_action)
    private val glyph = resources.getDimensionPixelSize(R.dimen.kit_key_glyph)
    private val pad = resources.getDimensionPixelSize(R.dimen.kit_key_pad)
    private val gap = resources.getDimensionPixelSize(R.dimen.kit_key_gap)

    init {
        orientation = HORIZONTAL
        // the row owns the gap between its keys: a key never carries a margin of its own
        dividerDrawable = GradientDrawable().apply { setSize(gap, 0) }
        showDividers = SHOW_DIVIDER_MIDDLE
    }

    private fun keys(): List<MaterialButton> =
        (0 until childCount).map { getChildAt(it) }.filterIsInstance<MaterialButton>().filter { it.visibility != GONE }

    /** Sets `key`'s word, whether it shows it now or has given it up for its glyph. */
    fun setWord(key: MaterialButton, word: CharSequence) {
        words[key] = word
        key.contentDescription = word
        if (key in glyphOnly) return
        key.text = word
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val all = keys()
        for (k in all) if (k !in words) words[k] = k.text
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            // decide from the keys' widths with their words, then change only the keys whose state differs, so a
            // pass that decides the same changes nothing and asks for no new layout
            val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            var total = all.sumOf { wordWidth(it) } + gap * (all.size - 1).coerceAtLeast(0)
            val give = HashSet<MaterialButton>()
            for (k in all.asReversed()) {
                if (total <= room) break
                total -= wordWidth(k) - keyHeight
                give.add(k)
            }
            for (k in all) if (k in give) showGlyph(k) else showWord(k)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** A key's width with its word: its side room, its glyph, the gap to its word, the word. */
    private fun wordWidth(k: MaterialButton): Int {
        val word = words[k] ?: k.text
        val shown = k.transformationMethod?.getTransformation(word, k) ?: word
        val text = kotlin.math.ceil(k.paint.measureText(shown, 0, shown.length)).toInt()
        val withGlyph = if (k.icon != null) glyph + gap else 0
        return maxOf(keyHeight, pad + withGlyph + text + pad)
    }

    private fun showGlyph(k: MaterialButton) {
        if (!glyphOnly.add(k)) return
        k.text = ""
        k.contentDescription = words[k]
        k.iconPadding = 0
        val side = (keyHeight - glyph) / 2
        k.setPaddingRelative(side, k.paddingTop, side, k.paddingBottom)
    }

    private fun showWord(k: MaterialButton) {
        if (!glyphOnly.remove(k)) return
        k.text = words[k]
        k.iconPadding = gap
        k.setPaddingRelative(pad, k.paddingTop, pad, k.paddingBottom)
    }

    companion object {
        /**
         * The head's first key while its record plays: Pause (or Stop, for a station) with the pause glyph; else
         * Play (or Tune in) with the play glyph. One swap for every head; it was copied into four pages.
         */
        @JvmStatic
        @JvmOverloads
        fun showPlaying(
            key: MaterialButton,
            playing: Boolean,
            @StringRes idle: Int = R.string.cassette_play,
            @StringRes active: Int = R.string.cassette_pause,
        ) {
            key.setIconResource(if (playing) R.drawable.cs_pause_glyph else R.drawable.cs_play_glyph)
            word(key, key.context.getString(if (playing) active else idle))
        }

        /** Sets a key's word and glyph through its row, so a key that has given up its word keeps its new one. */
        @JvmStatic
        fun show(key: MaterialButton, @StringRes word: Int, @DrawableRes glyph: Int) {
            key.setIconResource(glyph)
            word(key, key.context.getString(word))
        }

        private fun word(key: MaterialButton, word: CharSequence) {
            val row = key.parent as? CassettePillRow
            if (row != null) row.setWord(key, word) else key.text = word
        }
    }
}
