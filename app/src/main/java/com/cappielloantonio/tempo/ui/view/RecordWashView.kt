package com.cappielloantonio.tempo.ui.view

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.core.content.ContextCompat
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.CoverTint
import digital.cassette.kit.CassetteKitTokens
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * cassette: one wash behind a record, the iPhone player's recipe at the kit's numbers (`CassetteKitTokens.Wash`,
 * the now-playing round). Three layers inside the host's own corners, bottom to top:
 *
 * 1. **The room**, a flat fill of the record's colour at one steady strength ([CoverTint.room]).
 * 2. **The light**, the cover itself, downsampled and blurred so it reads as a field, never a picture: a square of
 *    the host's long side × `lightScale`, its centre `lightCentre` of the length from the cover's end. 0.75 while
 *    the record plays, 0.62 paused, easing over `liftMs`. No tint, no saturation change.
 * 3. **The glass**, the paper's sunken surface, thinnest by the cover and thickest under the words (`glassStops`).
 *
 * No breathing: only the light's strength moves, with play and pause; with animations off nothing moves.
 */
class RecordWashView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** The end of the host its cover sits at: the light's centre and the glass's thin end. */
    enum class CoverEnd { START, END }

    var coverEnd: CoverEnd = CoverEnd.START
        set(value) { field = value; glassShader = null; invalidate() }

    /** Lifts the light while the record plays and settles it when paused. */
    var isPlaying: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            lift(if (value) CassetteKitTokens.Wash.lightPlaying else CassetteKitTokens.Wash.lightPaused)
        }

    private var room: Int = CoverTint.NEUTRAL.room()
    private var tiny: Bitmap? = null
    private var coverKey: String? = null
    private var lightAlpha: Float = CassetteKitTokens.Wash.lightPaused
    private var lightAnimator: ValueAnimator? = null
    private var roomAnimator: ValueAnimator? = null
    private var glassShader: LinearGradient? = null
    private var glassWidth = 0

    private val roomPaint = Paint()
    private val lightPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glassPaint = Paint()
    private val lightRect = RectF()
    private val srcRect = Rect()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The record's colour: the room changes to it over `changeMs`, a colour change, never a fade. */
    fun setTint(tint: CoverTint) {
        val next = tint.room()
        if (next == room && roomAnimator == null) return
        roomAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow) {
            roomAnimator = null
            room = next
            invalidate()
            return
        }
        roomAnimator = ValueAnimator.ofObject(ArgbEvaluator(), room, next).apply {
            duration = CassetteKitTokens.Wash.changeMs.toLong()
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { room = it.animatedValue as Int; invalidate() }
            start()
        }
    }

    /** Lights the wash with this cover; null leaves the room and glass alone. */
    fun setCover(coverArtId: String?, type: CustomGlideRequest.ResourceType) {
        if (coverArtId.isNullOrEmpty()) {
            coverKey = null; tiny = null; invalidate(); return
        }
        val builder = CustomGlideRequest.Builder.from(context, coverArtId, type)
        val key = (builder.cacheKey() ?: coverArtId) + "|wash"
        if (key == coverKey && tiny != null) return
        coverKey = key
        cache.get(key)?.let { tiny = it; invalidate(); return }
        // a new record's light arrives without a fade-in: the room already says which record this is
        tiny = null
        invalidate()
        builder.buildBitmap(96).into(object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                val copy = resource.copy(Bitmap.Config.ARGB_8888, false) ?: return
                blurrer.execute {
                    val made = CoverGlowView.makeTiny(copy, CassetteKitTokens.Wash.lightDownsample, BOX_RADIUS)
                    cache.put(key, made)
                    main.post { if (coverKey == key) { tiny = made; invalidate() } }
                }
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        })
    }

    private fun lift(target: Float) {
        lightAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow) {
            lightAnimator = null
            lightAlpha = target
            invalidate()
            return
        }
        lightAnimator = ValueAnimator.ofFloat(lightAlpha, target).apply {
            duration = CassetteKitTokens.Wash.liftMs.toLong()
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { lightAlpha = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        lightAnimator?.end()
        roomAnimator?.end()
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        // the glass is the paper's own sunken surface: a switch between light and dark repaints it
        glassShader = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        roomPaint.color = room
        canvas.drawRect(0f, 0f, w, h, roomPaint)

        tiny?.let { bmp ->
            val side = max(w, h) * CassetteKitTokens.Wash.lightScale
            val along = CassetteKitTokens.Wash.lightCentre
            val cx = if (coverEnd == CoverEnd.START) w * along else w * (1f - along)
            lightRect.set(cx - side / 2f, h / 2f - side / 2f, cx + side / 2f, h / 2f + side / 2f)
            srcRect.set(0, 0, bmp.width, bmp.height)
            lightPaint.alpha = (lightAlpha * 255).roundToInt()
            canvas.drawBitmap(bmp, srcRect, lightRect, lightPaint)
        }

        if (glassShader == null || glassWidth != width) {
            val sunken = ContextCompat.getColor(context, R.color.cs_sunken) and 0x00FFFFFF
            val stops = CassetteKitTokens.Wash.glassStops
            val colors = IntArray(stops.size) { (stops[it].first * 255).roundToInt() shl 24 or sunken }
            val positions = FloatArray(stops.size) { stops[it].second }
            glassShader = if (coverEnd == CoverEnd.START) {
                LinearGradient(0f, 0f, w, 0f, colors, positions, Shader.TileMode.CLAMP)
            } else {
                LinearGradient(w, 0f, 0f, 0f, colors, positions, Shader.TileMode.CLAMP)
            }
            glassWidth = width
        }
        glassPaint.shader = glassShader
        canvas.drawRect(0f, 0f, w, h, glassPaint)
    }

    companion object {
        /** Three box passes of r come to a Gaussian of about sqrt(r(r+1)): the smallest r that reaches the kit's blur. */
        private val BOX_RADIUS: Int = run {
            val blur = CassetteKitTokens.Wash.lightBlur
            var r = 1
            while (r * (r + 1) < blur * blur) r++
            r
        }

        private val cache = LruCache<String, Bitmap>(32)
        private val blurrer = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
    }
}
