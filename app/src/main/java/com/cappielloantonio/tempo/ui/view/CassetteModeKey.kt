package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.CassetteQueueModes
import com.cappielloantonio.tempo.util.CassetteQueueModes.State
import digital.cassette.kit.CassetteKitTokens

/**
 * A mode key in Up Next's head (round 7b): Shuffle, Repeat and Keep playing, the kit's QueueModes. Three of them sit
 * in a key row's toolbar form (CassettePillRow, `app:pillRowForm="toolbar"`), `kit_space_xs` 4 apart.
 *
 * - Its box is the kit's touch, `Control.touch` 44, and its glyph the kit's `ICON.row`, `kit_icon_size_row` 15, as
 *   QueueModes draws it (the kit draws 15 where the spec says 17; the kit wins).
 * - On, the glyph lights in the accent and is never filled; off, it's the ink; Keep playing while repeat holds it is
 *   faded to the kit's `Opacity.disabled`.
 * - Its name stays its words ("Shuffle", "Repeat", "Keep playing") and its state is said apart, as the kit names
 *   them: on or off, off, all or this song, on, off or waiting while repeat is on.
 */
class CassetteModeKey @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.imageButtonStyle,
) : AppCompatImageButton(context, attrs, defStyleAttr) {

    private val box = (CassetteKitTokens.Control.touch * resources.displayMetrics.density).toInt()
    private val glyph = resources.getDimensionPixelSize(R.dimen.kit_icon_size_row)

    init {
        val ripple = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        setBackgroundResource(ripple.resourceId)
        scaleType = ScaleType.FIT_CENTER
        val side = (box - glyph) / 2
        setPadding(side, side, box - glyph - side, box - glyph - side)
        imageTintList = ContextCompat.getColorStateList(context, R.color.cs_ink)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(box, widthMeasureSpec), resolveSize(box, heightMeasureSpec))
    }

    /** Shows the key's state and says it (TalkBack: "Repeat, this song"). */
    fun show(mode: CassetteQueueModes.Mode) {
        imageTintList = ContextCompat.getColorStateList(context, if (mode.state == State.ON) R.color.cs_accent else R.color.cs_ink)
        alpha = if (mode.state == State.WAITING) ResourcesCompat.getFloat(resources, R.dimen.kit_opacity_disabled) else 1f
        ViewCompat.setStateDescription(this, context.getString(mode.said))
    }

    /** The room between the key's edge and its glyph, in px: a head lines its last glyph up with its own side. */
    fun glyphInset(): Int = (box - glyph) / 2
}
