package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.cappielloantonio.tempo.R
import kotlin.math.ceil

/**
 * The one shadow under a cover (tokens.json `shadow.cover`, the website's --cover-shadow; round 1202, the founder:
 * "the shadow under that album cover is DARK. Can we pull off on that a bit? Is there a standard we can converge back
 * to?"), as the iPhone's CoverShadow draws it. A CSS box-shadow: the cover's shape drawn `-spread` smaller each way,
 * dropped `y`, blurred by `blur` (a Gaussian of half the blur), in kit_shadow_cover: a warm brown at 0.5 on the light
 * paper, black at 0.72 on the dark. Never the record's colour.
 *
 * Android's elevation shadows can't be this one: their blur and their drop come from the system's light (a cover lower
 * on the screen casts further), their darkness from the theme, and they never draw smaller than the outline. So this
 * draws the website's shadow itself, and the covers it serves carry no elevation.
 *
 * It draws under one cover, [target] (`app:coverShadowTarget`), and follows it: its place, its size, its turn, whether it
 * shows. Put it just before that cover, in a parent the two share, as big as the parent: the overlapping fans keep
 * each cover's shadow under that cover and over the ones behind it. The blur is drawn once per size into a bitmap.
 */
class CoverShadowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** The cover this shadow is under. */
    var target: View? = null
        set(value) {
            if (field === value) return
            field?.removeOnLayoutChangeListener(follow)
            field = value
            value?.addOnLayoutChangeListener(follow)
            invalidate()
        }

    /** The cover's corner, in px (ignored for a circle). */
    var cornerRadius = 0f
        set(value) {
            field = value
            invalidate()
        }

    /** An artist's circle rather than a rounded square. */
    var oval = false
        set(value) {
            field = value
            invalidate()
        }

    private val targetId: Int
    private val y = resources.getDimension(R.dimen.kit_shadow_cover_y)
    private val blur = resources.getDimension(R.dimen.kit_shadow_cover_blur)
    private val spread = resources.getDimension(R.dimen.kit_shadow_cover_spread)
    private val follow = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }
    private var drawn: Bitmap? = null
    private var drawnKey: List<Any>? = null
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.CoverShadowView)
        targetId = a.getResourceId(R.styleable.CoverShadowView_coverShadowTarget, NO_ID)
        cornerRadius = a.getDimension(R.styleable.CoverShadowView_coverShadowCorner, 0f)
        oval = a.getBoolean(R.styleable.CoverShadowView_coverShadowOval, false)
        a.recycle()
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (target == null && targetId != NO_ID) target = (parent as? View)?.findViewById(targetId)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        // the paper turned: the colour is read again on the next draw
        drawnKey = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = target ?: return
        if (t.visibility != VISIBLE || t.width == 0 || t.height == 0) return
        val origin = originOf(t) ?: return
        val bitmap = shadowFor(t.width, t.height) ?: return
        val pad = padding()
        canvas.save()
        if (t.rotation != 0f) canvas.rotate(t.rotation, origin.first + t.pivotX, origin.second + t.pivotY)
        canvas.drawBitmap(bitmap, origin.first - spread - pad, origin.second - spread - pad + y, bitmapPaint)
        canvas.restore()
    }

    /** The cover's top-left in this view's space, through the parents the two share (none of them turned). */
    private fun originOf(t: View): Pair<Float, Float>? {
        val home = parent as? View ?: return null
        var x = 0f
        var yy = 0f
        var v: View = t
        while (v !== home) {
            x += v.left + v.translationX
            yy += v.top + v.translationY
            val up = v.parent as? View ?: return null
            if (up !== home) {
                x -= up.scrollX
                yy -= up.scrollY
            }
            v = up
        }
        return (x - left - translationX) to (yy - top - translationY)
    }

    /** How far the blur reaches past the shape: three of its Gaussian's deviations. */
    private fun padding(): Float = ceil(blur / 2f * 3f)

    /** The blurred shape for a cover `w` x `h`, drawn once per size, corner, shape and paper. */
    private fun shadowFor(w: Int, h: Int): Bitmap? {
        val color = ContextCompat.getColor(context, R.color.kit_shadow_cover)
        val key = listOf(w, h, cornerRadius, oval, color)
        if (key == drawnKey) return drawn
        val inset = -spread
        val shapeW = w - 2 * inset
        val shapeH = h - 2 * inset
        drawn?.recycle()
        drawn = null
        drawnKey = key
        if (shapeW <= 0f || shapeH <= 0f) return null
        val pad = padding()
        val bitmap = Bitmap.createBitmap(ceil(shapeW + 2 * pad).toInt(), ceil(shapeH + 2 * pad).toInt(), Bitmap.Config.ARGB_8888)
        val sigma = blur / 2f
        // Skia's blur takes a radius, read as a deviation of radius x 0.57735 + 0.5
        val radius = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
        val shape = RectF(pad, pad, pad + shapeW, pad + shapeH)
        val c = Canvas(bitmap)
        if (oval) c.drawOval(shape, paint) else (cornerRadius - inset).coerceAtLeast(0f).let { c.drawRoundRect(shape, it, it, paint) }
        drawn = bitmap
        return bitmap
    }
}
