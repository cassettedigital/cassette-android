package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.content.ContextCompat
import com.cappielloantonio.tempo.R

/**
 * A player key beside the play key (round 7b): Previous, Next, the seek keys and a station's album key, the kit's
 * PlayerTransport side key (`.side`). Its box and its glyph, in the ink and centred, are its job's
 * (`app:transportKeyJob`): side, the kit's 56 box (`kit_player_disc_side_key`) with a 28 glyph (`kit_player_disc_side`):
 * Previous, Next, the album key; or skip, the kit's 44 touch (`cs_control_touch`) with a 17 glyph
 * (`kit_icon_size_control`): a podcast's seek keys, five keys in a row (at 28 in 56 they nearly touched, and crowded
 * the disc, on the iPhone SE). It squeezes to the kit's 0.92 while pressed. Disabled, it fades to the kit's
 * `Opacity.disabled`: Media3 fades its own keys by `exo_media_button_opacity_percentage_disabled`, which Cassette
 * sets to the same 40 (values/cassette_player.xml); a key Media3 doesn't drive calls [setUsable].
 *
 * Media3 still finds `exo_prev`, `exo_next`, `exo_rew` and `exo_ffwd` by their ids, sets their pictures and words
 * and shows or hides them; the key only draws.
 */
class CassetteTransportKey @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.imageButtonStyle,
) : AppCompatImageButton(context, attrs, defStyleAttr) {

    /** The key's job, and so its box and its glyph. */
    enum class Job(val box: Int, val glyph: Int) {
        SIDE(R.dimen.kit_player_disc_side_key, R.dimen.kit_player_disc_side),
        SKIP(R.dimen.cs_control_touch, R.dimen.kit_icon_size_control),
    }

    private val job: Job
    private val box: Int
    private val glyph: Int

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.CassetteTransportKey)
        job = Job.values()[a.getInt(R.styleable.CassetteTransportKey_transportKeyJob, Job.SIDE.ordinal)]
        a.recycle()
        box = resources.getDimensionPixelSize(job.box)
        glyph = resources.getDimensionPixelSize(job.glyph)
        val ripple = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        setBackgroundResource(ripple.resourceId)
        scaleType = ScaleType.FIT_CENTER
        imageTintList = ContextCompat.getColorStateList(context, R.color.cs_ink)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resolveSize(box, widthMeasureSpec)
        val h = resolveSize(box, heightMeasureSpec)
        setMeasuredDimension(w, h)
        // the glyph centred in the box the key gets (its slot's), at its job's size
        val x = ((w - glyph) / 2).coerceAtLeast(0)
        val y = ((h - glyph) / 2).coerceAtLeast(0)
        if (paddingLeft != x || paddingTop != y) setPadding(x, y, (w - glyph - x).coerceAtLeast(0), (h - glyph - y).coerceAtLeast(0))
    }

    /** A key Media3 doesn't drive (the station's album key): usable, or faded to the kit's disabled. */
    fun setUsable(usable: Boolean) {
        isEnabled = usable
        alpha = if (usable) 1f else androidx.core.content.res.ResourcesCompat.getFloat(resources, R.dimen.kit_opacity_disabled)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        // the kit's side key squeezes to 0.92 while pressed (`.side:active`)
        val to = if (isPressed) PRESSED else 1f
        if (scaleX != to) {
            animate().scaleX(to).scaleY(to).setDuration(resources.getInteger(R.integer.kit_motion_quick).toLong()).start()
        }
    }

    companion object {
        /** The kit's side key while pressed (`.side:active { transform: scale(0.92) }`). */
        const val PRESSED = 0.92f
    }
}
