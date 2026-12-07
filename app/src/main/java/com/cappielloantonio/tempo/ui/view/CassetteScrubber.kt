package com.cappielloantonio.tempo.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.CassetteTimes

/**
 * Now Playing's scrubber (round 7b), the kit's Scrubber: Media3's DefaultTimeBar, so seeking, the keys and TalkBack's
 * words stay Media3's, with the line drawn here (style `Cassette.Scrubber`).
 *
 * - The line is `kit_scrubber_track` 4, rounded, the hairline under the played part in the record's tint. No dot,
 *   ever: the style sets Media3's three dot sizes to nothing.
 * - It catches a finger `kit_scrubber_hit_extra` 12 above and below the line (the style's touch height).
 * - While it's held, the line thickens to 1.75 times about its own middle, so nothing around it moves: this view
 *   keeps its size, the line is drawn thicker inside it, and the times are their own views under it. Drawn here
 *   rather than through Media3's dot, which would grow a thumb.
 * - Its times ([times]): played at the start, always, and left at the end ("-2:13"), or `–:––` there while the length
 *   is unknown, in the `metadata` role, `kit_space_sm` 8 under the line. While held they follow the finger.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class CassetteScrubber @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : DefaultTimeBar(context, attrs) {

    private val track = resources.getDimension(R.dimen.kit_scrubber_track)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = RectF()
    private val clip = Path()
    private var playedColor = ContextCompat.getColor(context, R.color.cs_tint_neutral_text)
    private var unplayedColor = ContextCompat.getColor(context, R.color.cs_hairline)
    private var at = 0L
    private var length = C.TIME_UNSET
    private var scrubAt = C.TIME_UNSET
    private var thick = 1f
    private var grow: ValueAnimator? = null
    private var timePlayed: TextView? = null
    private var timeLeft: TextView? = null

    init {
        val a = context.obtainStyledAttributes(attrs, androidx.media3.ui.R.styleable.DefaultTimeBar)
        playedColor = a.getColor(androidx.media3.ui.R.styleable.DefaultTimeBar_played_color, playedColor)
        unplayedColor = a.getColor(androidx.media3.ui.R.styleable.DefaultTimeBar_unplayed_color, unplayedColor)
        a.recycle()
        addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) {
                scrubAt = position
                hold(true)
            }

            override fun onScrubMove(timeBar: TimeBar, position: Long) {
                scrubAt = position
                paintTimes()
                invalidate()
            }

            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                if (!canceled) at = position
                scrubAt = C.TIME_UNSET
                hold(false)
            }
        })
    }

    /**
     * The times under the line: `played` at its start, `left` at its end. They hang from this view's top, so the
     * space between them and the line is the kit's: the 12 of hit over the line, the line, then `kit_space_sm`.
     */
    fun times(played: TextView, left: TextView) {
        timePlayed = played
        timeLeft = left
        val under = resources.getDimensionPixelSize(R.dimen.kit_scrubber_hit_extra) +
            resources.getDimensionPixelSize(R.dimen.kit_scrubber_track) +
            resources.getDimensionPixelSize(R.dimen.kit_space_sm)
        for (t in listOf(played, left)) {
            val lp = t.layoutParams as ViewGroup.MarginLayoutParams
            if (lp.topMargin != under) {
                lp.topMargin = under
                t.layoutParams = lp
            }
        }
        paintTimes()
    }

    private fun paintTimes() {
        val shown = if (scrubAt != C.TIME_UNSET) scrubAt else at
        timePlayed?.text = CassetteTimes.played(shown, length)
        timeLeft?.text = CassetteTimes.left(shown, length)
    }

    /** Held: the line grows to [HELD] times its height about its middle, at the kit's quick pace (0.15s). */
    private fun hold(held: Boolean) {
        paintTimes()
        grow?.cancel()
        grow = ValueAnimator.ofFloat(thick, if (held) HELD else 1f).apply {
            duration = resources.getInteger(R.integer.kit_motion_quick).toLong()
            addUpdateListener {
                thick = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun setPosition(position: Long) {
        super.setPosition(position)
        at = position
        paintTimes()
        invalidate()
    }

    override fun setDuration(duration: Long) {
        super.setDuration(duration)
        length = duration
        paintTimes()
        invalidate()
    }

    override fun setPlayedColor(playedColor: Int) {
        super.setPlayedColor(playedColor)
        this.playedColor = playedColor
        invalidate()
    }

    override fun setUnplayedColor(unplayedColor: Int) {
        super.setUnplayedColor(unplayedColor)
        this.unplayedColor = unplayedColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        if (right <= left) return
        val middle = height / 2f
        val h = track * thick
        line.set(left, middle - h / 2f, right, middle + h / 2f)
        // the kit's corner is half the line's own 4, and grows with it, as `scaleY` grows the website's
        val rx = track / 2f
        val ry = h / 2f
        paint.color = unplayedColor
        canvas.drawRoundRect(line, rx, ry, paint)
        val shown = if (scrubAt != C.TIME_UNSET) scrubAt else at
        if (!CassetteTimes.known(length) || shown <= 0) return
        val x = left + (right - left) * (shown.coerceAtMost(length).toFloat() / length)
        canvas.save()
        clip.reset()
        clip.addRoundRect(line, rx, ry, Path.Direction.CW)
        canvas.clipPath(clip)
        paint.color = playedColor
        canvas.drawRect(left, line.top, x, line.bottom, paint)
        canvas.restore()
    }

    companion object {
        /** The line held: 1.75 times its height, the kit's `.scrub[data-drag] .scrubTrack { transform: scaleY(1.75) }`. */
        const val HELD = 1.75f
    }
}
