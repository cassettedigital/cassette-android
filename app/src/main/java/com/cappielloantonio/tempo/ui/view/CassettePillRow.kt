package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.CassetteRowForms
import com.google.android.material.button.MaterialButton

/**
 * Two or more keys side by side, on one line: the kit's ActionRow on Android (the iPhone's CassetteKeyRow;
 * AND-06, design wave 6 stop 5). Every record head's keys are one of these (album, playlist, genre, artist,
 * station), so a head never builds its row by hand again.
 *
 * Each key sits at its own width, the kit's key gap apart: a CassetteKey's width is its widest word's, so the row
 * decides on that and a key never gives way or comes back because the music started. Short of room, a key gives up
 * its word for its glyph, last key first (Shuffle, then Play; Save, then Tune in), and takes it back when room
 * returns. A key without its word is a circle the key's height, and its word stays its name for TalkBack.
 *
 * A stretched row (`app:pillRowStretch`, the phones' stacked record heads) lays its keys as equal parts of its whole
 * width, the key gap apart, each with its words: build 8's halves, at today's keys (the founder, 2026-12-04). Only on a
 * screen too narrow for a part to hold a key's words does the last key give way to its glyph; a word is never cut.
 *
 * Round 7b adds the kit's two other forms (`app:pillRowForm`):
 * - transport, the player's keys (the kit's PlayerTransport, `justify-content: space-evenly`): each child is a slot at
 *   its own width, the room left over shared evenly before, between and after them. A slot holds its key, or the keys
 *   that take turns in it (Previous or the seek back key; Next, the seek on key or a station's album key), so a key
 *   Media3 hides for a moment leaves its slot empty and Play, in the middle slot, never moves. A slot that comes and
 *   goes with a mode (a podcast's speed and skip-silence keys, at the row's two ends) is a child of its own, and goes
 *   GONE with it. Slots too wide for the row together sit side by side on its middle, reaching into its margins.
 * - toolbar, small keys close together (Up Next's mode keys): each at its own width, `kit_space_xs` 4 apart, never
 *   giving way, the row as wide as its keys.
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

    /** The kit's ActionRow forms: keys (the head's), transport (the player's), toolbar (small keys close together). */
    enum class Form { KEYS, TRANSPORT, TOOLBAR }

    var form = Form.KEYS
        private set

    /** Equal parts of the row's whole width, each key with its words: a phone's stacked record head. */
    var stretch = false
        set(value) {
            field = value
            requestLayout()
        }

    init {
        orientation = HORIZONTAL
        // the row owns the gap between its keys: a key never carries a margin of its own
        dividerDrawable = GradientDrawable().apply { setSize(gap, 0) }
        showDividers = SHOW_DIVIDER_MIDDLE
        val a = context.obtainStyledAttributes(attrs, R.styleable.CassettePillRow)
        stretch = a.getBoolean(R.styleable.CassettePillRow_pillRowStretch, false)
        form = Form.values()[a.getInt(R.styleable.CassettePillRow_pillRowForm, Form.KEYS.ordinal)]
        a.recycle()
        when (form) {
            Form.TRANSPORT -> showDividers = SHOW_DIVIDER_NONE
            Form.TOOLBAR -> dividerDrawable = GradientDrawable().apply {
                setSize(resources.getDimensionPixelSize(R.dimen.kit_space_xs), 0)
            }
            Form.KEYS -> Unit
        }
        if (form != Form.KEYS) gravity = android.view.Gravity.CENTER_VERTICAL
    }

    /** The slots that take room: every child but a GONE one (a mode's slot that isn't in play). */
    private fun slots(): List<android.view.View> =
        (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }

    private fun measureTransport(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var tallest = 0
        var wide = 0
        for (s in slots()) {
            measureChild(s, widthMeasureSpec, heightMeasureSpec)
            tallest = maxOf(tallest, s.measuredHeight)
            wide += s.measuredWidth
        }
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) wide + paddingLeft + paddingRight
        else MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize(tallest + paddingTop + paddingBottom, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (form != Form.TRANSPORT) return super.onLayout(changed, l, t, r, b)
        // the player's keys keep the order a listener reads them in (Previous, Play, Next), in any language
        val shown = slots()
        val lefts = CassetteRowForms.evenly(width - paddingLeft - paddingRight, shown.map { it.measuredWidth })
        val inner = height - paddingTop - paddingBottom
        for ((i, s) in shown.withIndex()) {
            val x = paddingLeft + lefts[i]
            val y = paddingTop + (inner - s.measuredHeight) / 2
            s.layout(x, y, x + s.measuredWidth, y + s.measuredHeight)
        }
    }

    private fun keys(): List<MaterialButton> =
        (0 until childCount).map { getChildAt(it) }.filterIsInstance<MaterialButton>().filter { it.visibility != GONE }

    /** Sets `key`'s word, whether it shows it now or has given it up for its glyph. */
    fun setWord(key: MaterialButton, word: CharSequence) {
        words[key] = word
        (key as? CassetteKey)?.holds(word)
        key.contentDescription = word
        if (key in glyphOnly) return
        key.text = word
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (form == Form.TRANSPORT) return measureTransport(widthMeasureSpec, heightMeasureSpec)
        if (form == Form.TOOLBAR) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val all = keys()
        for (k in all) if (k !in words) words[k] = k.text.also { (k as? CassetteKey)?.holds(it) }
        if (stretch) {
            // equal parts, each key with its words. A key never shows a cut word: when a part is too narrow for a key's
            // widest words (a screen under 318dp), the last key with words gives way to its glyph, a circle, and the
            // rest share what it leaves (Shuffle first; Play keeps its words), as the website's row gives way
            val give = HashSet<MaterialButton>()
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                val worded = all.toMutableList()
                while (worded.size > 1) {
                    val share = (room - gap * (all.size - 1) - keyHeight * give.size) / worded.size
                    if (worded.all { wordWidth(it) <= share }) break
                    give.add(worded.removeAt(worded.size - 1))
                }
            }
            for (k in all) {
                val circle = k in give
                val lp = k.layoutParams as LayoutParams
                val width = if (circle) keyHeight else 0
                val weight = if (circle) 0f else 1f
                if (lp.width != width || lp.weight != weight) {
                    lp.width = width
                    lp.weight = weight
                    k.layoutParams = lp
                }
                if (circle) showGlyph(k) else showWord(k)
            }
        } else if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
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

    /** A key's width with its word (a CassetteKey's widest): its side room, its glyph, the gap to its word, the word. */
    private fun wordWidth(k: MaterialButton): Int {
        if (k is CassetteKey) return k.widest()
        val word = words[k] ?: k.text
        val shown = k.transformationMethod?.getTransformation(word, k) ?: word
        val text = kotlin.math.ceil(k.paint.measureText(shown, 0, shown.length)).toInt()
        val withGlyph = if (k.icon != null) glyph + gap else 0
        return maxOf(keyHeight, pad + withGlyph + text + pad)
    }

    private fun showGlyph(k: MaterialButton) {
        if (!glyphOnly.add(k)) return
        (k as? CassetteKey)?.glyphOnly = true
        k.text = ""
        k.contentDescription = words[k]
        k.iconPadding = 0
        val side = (keyHeight - glyph) / 2
        k.setPaddingRelative(side, k.paddingTop, side, k.paddingBottom)
    }

    private fun showWord(k: MaterialButton) {
        if (!glyphOnly.remove(k)) return
        (k as? CassetteKey)?.glyphOnly = false
        k.text = words[k]
        k.iconPadding = gap
        k.setPaddingRelative(pad, k.paddingTop, pad, k.paddingBottom)
    }

    companion object {
        /**
         * A record head's first key says what pressing it does (board #1360; the kit's PlayKey, the navigator's 11-25
         * call): Play while nothing of the record has started, Pause while it plays, Resume while the player is paused
         * on it part way. One swap for every record head; it holds all three words, so it is the widest one's width in
         * every state.
         */
        @JvmStatic
        fun showRecord(key: MaterialButton, current: Boolean, playing: Boolean) {
            (key as? CassetteKey)?.holds(R.string.cassette_play, R.string.cassette_pause, R.string.cassette_resume)
            val word = when {
                !current -> R.string.cassette_play
                playing -> R.string.cassette_pause
                else -> R.string.cassette_resume
            }
            key.setIconResource(if (current && playing) R.drawable.cs_pause_glyph else R.drawable.cs_play_glyph)
            word(key, key.context.getString(word))
        }

        /**
         * A station head's first key: Tune in, or Stop with the stop glyph while it plays (board #1358), as the On air
         * card's disc and the iPhone's station key draw it. It holds both words.
         */
        @JvmStatic
        fun showStation(key: MaterialButton, playing: Boolean) {
            (key as? CassetteKey)?.holds(R.string.cassette_tune_in, R.string.cassette_stop)
            key.setIconResource(if (playing) R.drawable.cs_stop_glyph else R.drawable.cs_play_glyph)
            word(key, key.context.getString(if (playing) R.string.cassette_stop else R.string.cassette_tune_in))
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
