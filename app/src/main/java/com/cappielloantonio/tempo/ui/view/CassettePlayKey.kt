package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.CassettePlayKeys
import kotlin.math.roundToInt

/**
 * The one play key (round 7b), the kit's PlayKey on Android and the iPhone's CassettePlayKey: a disc of the paper's
 * fill with its glyph in the ink on the fill, at a size picked by its job and never typed. Now Playing's key
 * (`exo_play_pause`, which Media3 still drives: it sets the picture and the words), a station row's and a record
 * tile's (the row job), the On now card's, Search's top result's and the resume card's (the card job).
 *
 * - Its face is the job's step (`kit_key_player` 78, `kit_key_card` 40, `kit_key_row` 34); its box is at least
 *   `kit_play_disc_hit` 44, the face centred in it.
 * - Its glyph is the face times `kit_play_disc_glyph_ratio` (the website's `.discFace svg`): 34 at 78, 18 at 40, 15 at
 *   34. The play triangle's one optical nudge is here ([CassettePlayKeys.nudgeDp]); no caller adds its own.
 * - Every face carries the website disc's shadow (the kit's `.discFace`, 4 down with a 6 blur at 45% black), as the
 *   kit draws it at every job. The key lets the shadow fall past its own box and its holder's, so the box stays the
 *   hit.
 * - Pressed, it squeezes to the website's 0.94. Selected only while its music plays (the caller says so:
 *   [setPlaying]).
 *
 * A caller shows play, pause or stop with [show] and its words; Media3 sets Now Playing's picture and words itself.
 */
class CassettePlayKey @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.imageButtonStyle,
) : AppCompatImageButton(context, attrs, defStyleAttr) {

    /** The key's job, and so its face: the kit's steps. */
    enum class Job(val face: Int) {
        PLAYER(R.dimen.kit_key_player),
        CARD(R.dimen.kit_key_card),
        ROW(R.dimen.kit_key_row),
    }

    var job: Job = Job.ROW
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    private var shown: CassettePlayKeys.Glyph? = null
    private var shownPicture: Drawable? = null
    private val dp = resources.displayMetrics.density
    private val hit = resources.getDimensionPixelSize(R.dimen.kit_play_disc_hit)
    private val ratio = ResourcesCompat.getFloat(resources, R.dimen.kit_play_disc_glyph_ratio)
    private val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.cs_fill)
        setShadowLayer(
            CassettePlayKeys.shadowRadiusPx(CassettePlayKeys.SHADOW_BLUR, dp), 0f, CassettePlayKeys.SHADOW_Y * dp,
            Color.argb((CassettePlayKeys.SHADOW_ALPHA * 255).roundToInt(), 0, 0, 0),
        )
    }

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.CassettePlayKey)
        job = Job.values()[a.getInt(R.styleable.CassettePlayKey_playKeyJob, Job.ROW.ordinal)]
        a.recycle()
        // the face is drawn here, not a background: the key's box is its hit, the face centred in it
        background = null
        scaleType = ScaleType.FIT_CENTER
        imageTintList = ContextCompat.getColorStateList(context, R.color.cs_on_fill)
        // a shadow layer on a shape draws in hardware from Android 9; before it, this key draws in software
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null)
        if (drawable == null) show(CassettePlayKeys.Glyph.PLAY, null)
    }

    private fun facePx(): Int = resources.getDimensionPixelSize(job.face)

    /** The glyph's side in px at this job's face (the website's 44%, rounded in dp). */
    private fun glyphPx(): Int = (CassettePlayKeys.glyphDp(facePx() / dp, ratio) * dp).roundToInt()

    /** Shows play, pause or stop, and says `words` (the caller's: "Play", "Pause", "Stop", "Tune in to WFMU"). */
    fun show(glyph: CassettePlayKeys.Glyph, words: CharSequence?) {
        setImageResource(
            when (glyph) {
                CassettePlayKeys.Glyph.PLAY -> R.drawable.cs_play_glyph
                CassettePlayKeys.Glyph.PAUSE -> R.drawable.cs_pause_glyph
                CassettePlayKeys.Glyph.STOP -> R.drawable.cs_stop_glyph
            }
        )
        shown = glyph
        shownPicture = drawable
        if (words != null) contentDescription = words
        invalidate()
    }

    fun show(glyph: CassettePlayKeys.Glyph, @StringRes words: Int) = show(glyph, context.getString(words))

    /** Selected only while its music plays (TalkBack hears it), as the website's key is pressed only then. */
    fun setPlaying(playing: Boolean) {
        isSelected = playing
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // the shadow falls 10 below the face, past a 78's own box and a 34's 44, and past the slot or the frame that
        // holds the key: the key's holder and the holder's own row let it fall (a shadow is never cut flat)
        var holder = parent
        repeat(2) {
            (holder as? ViewGroup)?.clipChildren = false
            holder = holder?.parent
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = CassettePlayKeys.boxDp(facePx().toFloat(), hit.toFloat()).roundToInt()
        setMeasuredDimension(resolveSize(side, widthMeasureSpec), resolveSize(side, heightMeasureSpec))
        place(measuredWidth, measuredHeight)
    }

    /** The glyph's box, centred in the key: Media3's picture or the caller's, at the job's glyph size. */
    private fun place(w: Int, h: Int) {
        if (w == 0 || h == 0) return
        val g = glyphPx()
        val x = (w - g) / 2
        val y = (h - g) / 2
        if (paddingLeft != x || paddingTop != y || paddingRight != w - g - x || paddingBottom != h - g - y) {
            setPadding(x, y, w - g - x, h - g - y)
        }
    }

    /** The triangle shows: the caller's [show], or Media3's words for Now Playing's key ("Play" while it shows it). */
    private fun showsPlay(): Boolean {
        if (shownPicture != null && drawable === shownPicture) return shown == CassettePlayKeys.Glyph.PLAY
        val play = context.getString(androidx.media3.ui.R.string.exo_controls_play_description)
        return play.contentEquals(contentDescription)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        // the website's squeeze while pressed, the whole key
        val to = if (isPressed) CassettePlayKeys.PRESSED else 1f
        if (scaleX != to) {
            animate().scaleX(to).scaleY(to).setDuration(resources.getInteger(R.integer.kit_motion_quick).toLong()).start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(width / 2f, height / 2f, facePx() / 2f, face)
        if (showsPlay()) {
            canvas.save()
            canvas.translate(CassettePlayKeys.nudgeDp(glyphPx() / dp) * dp, 0f)
            super.onDraw(canvas)
            canvas.restore()
        } else {
            super.onDraw(canvas)
        }
    }
}
