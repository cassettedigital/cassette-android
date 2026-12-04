package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.util.AttributeSet
import androidx.annotation.StringRes
import com.cappielloantonio.tempo.R
import com.google.android.material.button.MaterialButton

/**
 * One key, the website's (the kit's Button at the phone's density, styled Cassette.Pill): the one key part on
 * Android, the iPhone's CassetteKeyButton.
 *
 * A key is told every word it can show (Play and Pause, Tune in and Stop, Save and Saved) and is always as wide as
 * the widest, the words it shows now centred with their glyph in that room, so nothing beside it moves when its state
 * changes (the founder, 2026-12-04: "we should have them reach their maximum state size so they're not constantly
 * bouncing in size on interactions"; the website's PlayKey). Every glyph is the kit's 20, so only the words differ.
 * In a stretched row (a record head's) the row sets its width, and its words still sit centred.
 */
class CassetteKey @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MaterialButton(context, attrs) {

    /** Every word the key can show, beside the one it shows now. */
    private val held = LinkedHashSet<CharSequence>()

    /** Whether its row has asked it to show its glyph alone (it gave way). */
    internal var glyphOnly = false
        set(value) {
            field = value
            hold()
        }

    /** Names every word the key can show; it holds the widest from now on. */
    fun holds(vararg words: CharSequence) {
        held.addAll(words)
        hold()
    }

    /** As [holds], from strings. */
    fun holds(@StringRes vararg words: Int) {
        holds(*words.map { context.getString(it) as CharSequence }.toTypedArray())
    }

    /**
     * The key's width with its widest words: its side room, its glyph and the gap to its words, the words (in
     * capitals, as drawn), its side room; never less than a circle at its height.
     */
    fun widest(): Int {
        val pad = resources.getDimensionPixelSize(R.dimen.kit_key_pad)
        val glyph = resources.getDimensionPixelSize(R.dimen.kit_key_glyph)
        val gap = resources.getDimensionPixelSize(R.dimen.kit_key_gap)
        val height = resources.getDimensionPixelSize(R.dimen.kit_key_action)
        val words = held + listOfNotNull(text?.takeIf { it.isNotEmpty() })
        val text = words.maxOfOrNull { word ->
            val shown = transformationMethod?.getTransformation(word, this) ?: word
            kotlin.math.ceil(paint.measureText(shown, 0, shown.length)).toInt()
        } ?: 0
        val withGlyph = if (icon != null) glyph + gap else 0
        return maxOf(height, pad + withGlyph + text + pad)
    }

    /** The key's least width: its widest words' room, or nothing of its own while it is a circle. */
    private fun hold() {
        val want = if (glyphOnly || held.isEmpty()) 0 else widest()
        if (minWidth != want) minWidth = want
    }
}
