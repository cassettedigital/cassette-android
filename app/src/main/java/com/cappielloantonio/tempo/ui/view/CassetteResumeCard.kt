package com.cappielloantonio.tempo.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.text.StaticLayout
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.media3.common.C
import androidx.media3.session.MediaBrowser
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.CoverTint
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.common.util.concurrent.ListenableFuture
import digital.cassette.kit.CassetteKitTokens
import java.util.Locale
import kotlin.math.roundToInt

/**
 * cassette: Home's Resume card, "this is what you were playing" (the now-playing round, nowplaying/spec.md §3), the
 * iPhone's ResumeCardCell on Android. The record's wash behind the whole card ([RecordWashView]); the record's name in
 * the card title's capitals, up to three lines, then cut at a whole word; the artist in the record's ink; under them,
 * a quiet progress line while the card knows where the song is, its room held so the words never move when it comes
 * and goes. The words' block is centred on the card, on the disc's line. One disc on the card's right side, centred,
 * as today's card has it, plays the record, or pauses it while it plays. No RESUME label and no mono: the card is the
 * section. The cover at the card's start, the words beside it, the glass running across from the cover: layout A,
 * `beside`, the founder's pick of 2026-11-29.
 */
class CassetteResumeCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** The disc was pressed; [current] says whether the player holds this record now (playing or paused). */
    fun interface OnDisc {
        fun onDisc(current: Boolean)
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).roundToInt()

    private val wash = RecordWashView(context)
    private val cover = ShapeableImageView(context)
    private val name = WholeWordName(context)
    private val artist = TextView(context)
    private val track = FrameLayout(context)
    private val fill = View(context)
    private val disc = ImageButton(context)
    private val words = LinearLayout(context)

    private var onDisc: OnDisc? = null
    private var browserFuture: ListenableFuture<MediaBrowser>? = null
    private var albumId: String? = null
    private var coverArtId: String? = null
    private var savedMs = 0L
    private var durationMs = 0L
    private var tint: CoverTint = CoverTint.NEUTRAL
    private var playing = false
    private var current = false
    private var progress: Float? = null

    private val ticker = object : Runnable {
        override fun run() {
            readPlayer()
            postDelayed(this, TICK_MS)
        }
    }

    init {
        val corner = resources.getDimension(R.dimen.kit_radius_lit_card)
        background = GradientDrawable().apply {
            cornerRadius = corner
            setColor(ContextCompat.getColor(context, R.color.cs_elevated))
        }
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        // the glass's lit rim: the paper's ink at 6%, a hairline
        foreground = GradientDrawable().apply {
            cornerRadius = corner
            setColor(Color.TRANSPARENT)
            setStroke(1, withAlpha(ContextCompat.getColor(context, R.color.cs_ink), 0.06f))
        }

        addView(wash, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        buildWords()
        buildDisc()
        buildCard()
        applyTint(CoverTint.NEUTRAL)
        setPlayback(playing = false, progress = null)
    }

    private fun buildCard() {
        cover.shapeAppearanceModel = ShapeAppearanceModel.builder(context, 0, R.style.CassetteArtworkTile).build()
        cover.strokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.cs_tile_ring))
        cover.strokeWidth = density
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(cover, LayoutParams(dp(COVER), dp(COVER), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = dp(PAD)
        })
        // the words, and the progress line under them, stop a gap before the disc's column. Their room runs from the
        // cover's top, less the air above the name's capitals, to the cover's foot: centred in it, what shows (the
        // capitals down to the progress line) sits on the disc's line, and a long name stays inside the cover's height
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            marginStart = dp(PAD + COVER + GAP)
            marginEnd = dp(PAD + DISC + GAP)
            topMargin = dp(PAD) - nameCapInset()
            bottomMargin = dp(PAD)
        })
        // the disc on the card's right side, centred: nothing sits on the cover
        addView(disc, LayoutParams(dp(DISC), dp(DISC), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = dp(PAD)
        })
    }

    /** The empty room between the name's line top and its capitals (the font's ascent over its cap height). */
    private fun nameCapInset(): Int {
        val caps = Rect()
        name.paint.getTextBounds("H", 0, 1, caps)
        return (-name.paint.fontMetricsInt.ascent - caps.height()).coerceAtLeast(0)
    }

    private fun buildWords() {
        words.orientation = LinearLayout.VERTICAL
        // the words' block is centred on the card, on the disc's line; a long name grows it both ways
        words.gravity = Gravity.CENTER_VERTICAL
        words.clipChildren = false
        words.clipToPadding = false

        TextViewCompat.setTextAppearance(name, R.style.Cassette_Role_CardTitle)
        name.includeFontPadding = false
        // up to three lines (the founder, 2026-11-29), then cut at a whole word
        name.maxLines = 3
        name.ellipsize = TextUtils.TruncateAt.END
        words.addView(name, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        TextViewCompat.setTextAppearance(artist, R.style.Cassette_Role_Answer)
        artist.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.kit_type_answer_compact))
        artist.includeFontPadding = false
        artist.maxLines = 1
        artist.ellipsize = TextUtils.TruncateAt.END
        words.addView(artist, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4f)
        })

        // the progress: the track at 14% of the ink, the played part in the record's ink; its room stays when it hides
        track.background = GradientDrawable().apply {
            cornerRadius = dp(PROGRESS).toFloat() / 2f
            setColor(withAlpha(ContextCompat.getColor(context, R.color.cs_ink), PROGRESS_TRACK))
        }
        track.clipToOutline = true
        track.outlineProvider = ViewOutlineProvider.BACKGROUND
        fill.pivotX = 0f
        fill.scaleX = 0f
        track.addView(fill, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        words.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(PROGRESS)).apply {
            topMargin = dp(8f)
        })
    }

    private fun buildDisc() {
        // the frame's card disc (the kit's card step, 40) and its rounded glyph, as today's card drew it
        disc.background = ContextCompat.getDrawable(context, R.drawable.cs_cream_disc)
        disc.scaleType = ImageView.ScaleType.FIT_CENTER
        val surface = TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorSurface, surface, true)
        disc.imageTintList = ColorStateList.valueOf(surface.data)
        disc.setOnClickListener {
            onDisc?.onDisc(current)
            // the glyph follows the player as soon as it answers
            postDelayed({ readPlayer() }, 300)
        }
    }

    /** The player the card asks, once a second while it shows, whether its record plays and where. */
    fun setPlayer(future: ListenableFuture<MediaBrowser>?) {
        browserFuture = future
        readPlayer()
    }

    fun setOnDisc(listener: OnDisc?) {
        onDisc = listener
    }

    /**
     * The record: its name and artist; [savedMs] of [durationMs] is where its song stopped, the progress line's
     * stand-in while the player holds another record or none.
     */
    fun show(
        recordName: String,
        artistName: String?,
        coverArtId: String?,
        albumId: String?,
        savedMs: Long,
        durationMs: Long,
    ) {
        name.setName(recordName.uppercase(Locale.getDefault()))
        artist.text = artistName.orEmpty()
        artist.visibility = if (artistName.isNullOrEmpty()) GONE else VISIBLE
        contentDescription = listOfNotNull(
            context.getString(R.string.home_resume_eyebrow) + " " + recordName,
            artistName?.takeIf { it.isNotEmpty() },
        ).joinToString(", ")
        this.savedMs = savedMs
        this.durationMs = durationMs
        val newRecord = albumId != this.albumId || coverArtId != this.coverArtId
        this.albumId = albumId
        if (newRecord) {
            this.coverArtId = coverArtId
            CustomGlideRequest.Builder
                .from(context, coverArtId, CustomGlideRequest.ResourceType.Song)
                .build()
                .into(cover)
            wash.setCover(coverArtId, CustomGlideRequest.ResourceType.Song)
            applyTint(CoverTint.NEUTRAL)
            CoverTint.resolve(context, coverArtId, CustomGlideRequest.ResourceType.Song) { resolved ->
                if (coverArtId == this.coverArtId) applyTint(resolved)
            }
            settleCover()
        }
        readPlayer()
    }

    private fun applyTint(next: CoverTint) {
        tint = next
        val ink = next.text(context)
        artist.setTextColor(ink)
        fill.background = GradientDrawable().apply {
            cornerRadius = dp(PROGRESS).toFloat() / 2f
            setColor(ink)
        }
        wash.setTint(next)
    }

    /** The cover settles in once when a new record arrives: up 8 from 0.985, on the kit's spring. Never a fade. */
    private fun settleCover() {
        if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return
        val spring = CassetteKitTokens.Motion.springCurve
        cover.translationY = dp(8f).toFloat()
        cover.scaleX = 0.985f
        cover.scaleY = 0.985f
        cover.animate()
            .translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(CassetteKitTokens.Motion.cover)
            .setInterpolator(PathInterpolator(spring.x1, spring.y1, spring.x2, spring.y2))
            .start()
    }

    private fun readPlayer() {
        val future = browserFuture
        // Home releases its player when it stops; a released one answers nothing
        val browser = if (future != null && future.isDone) {
            runCatching { future.get() }.getOrNull()?.takeIf { it.isConnected }
        } else {
            null
        }
        val item = browser?.currentMediaItem
        val itemAlbum = item?.mediaMetadata?.extras?.getString("albumId")
        current = albumId != null && itemAlbum == albumId
        if (current && browser != null) {
            val duration = browser.duration
            val known = if (duration != C.TIME_UNSET && duration > 0) {
                (browser.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
            } else {
                saved()
            }
            setPlayback(browser.isPlaying, known)
        } else {
            setPlayback(false, saved())
        }
    }

    private fun saved(): Float? =
        if (savedMs > 0 && durationMs > 0) (savedMs.toFloat() / durationMs).coerceIn(0f, 1f) else null

    private fun setPlayback(playing: Boolean, progress: Float?) {
        if (playing != this.playing || disc.drawable == null) {
            this.playing = playing
            disc.setImageResource(if (playing) R.drawable.cs_pause_glyph else R.drawable.cs_play_glyph)
            // the play glyph sits a point right of centre, as on every play disc
            disc.setPaddingRelative(dp(if (playing) 11f else 12f), dp(11f), dp(11f), dp(11f))
            disc.contentDescription = context.getString(if (playing) R.string.cassette_pause else R.string.cassette_play)
        }
        wash.isPlaying = playing
        val wasShown = track.visibility == VISIBLE
        // hidden, never gone: the name and the artist hold their place whether the line shows or not
        track.visibility = if (progress == null) INVISIBLE else VISIBLE
        val previous = this.progress
        this.progress = progress
        if (progress == null) return
        // the played part moves on a 1s linear step while it plays; a jump back (a new song) doesn't animate, and
        // nothing moves with animations off
        val moves = playing && wasShown && (previous ?: 0f) <= progress && ValueAnimator.areAnimatorsEnabled()
        fill.animate().cancel()
        if (moves) {
            fill.animate().scaleX(progress).setDuration(TICK_MS).setInterpolator(LinearInterpolator()).start()
        } else {
            fill.scaleX = progress
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    /**
     * The record's name, cut at a whole word. A name too long for its lines ends on the last word that fits, with the
     * ellipsis right after it ("OF THE…", never "OF THE …" or "DRIV…"). The view's own ellipsis stays as the fallback
     * for one word longer than a whole line.
     */
    private class WholeWordName(context: Context) : TextView(context) {
        private var full: CharSequence = ""
        private var fittedWidth = -1

        fun setName(name: CharSequence) {
            if (name.toString() == full.toString()) return
            full = name
            // Home sets the card again on every change of history or queue, and a TextView of fixed width swaps
            // new text in without measuring again: cut it here at the width it already has, or the view's own
            // ellipsis comes back ("OF THE …")
            val room = width - compoundPaddingLeft - compoundPaddingRight
            if (room > 0) {
                fittedWidth = room
                text = fit(room)
            } else {
                fittedWidth = -1
                text = name
            }
            requestLayout()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val room = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && room > 0 && room != fittedWidth) {
                // decide once per width, and change the text only when the answer differs, so a pass that decides
                // the same asks for no new layout
                fittedWidth = room
                val shown = fit(room)
                if (shown.toString() != text.toString()) text = shown
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }

        private fun lines(candidate: CharSequence, room: Int): Int =
            StaticLayout.Builder.obtain(candidate, 0, candidate.length, paint, room)
                .setIncludePad(includeFontPadding)
                .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
                .setBreakStrategy(breakStrategy)
                .setHyphenationFrequency(hyphenationFrequency)
                .build()
                .lineCount

        private fun fit(room: Int): CharSequence {
            if (maxLines <= 0 || lines(full, room) <= maxLines) return full
            val words = full.toString().split(' ').filter { it.isNotEmpty() }
            for (count in words.size - 1 downTo 1) {
                // no stray mark before the ellipsis either: "THE DRIVER:" ends "THE DRIVER…"
                val kept = words.take(count).joinToString(" ").trimEnd(',', ';', ':', '-', '\u2013', '\u2014', '/', '&')
                if (kept.isEmpty()) continue
                val candidate = kept + ELLIPSIS
                if (lines(candidate, room) <= maxLines) return candidate
            }
            return full
        }

        companion object {
            private const val ELLIPSIS = "\u2026"
        }
    }

    companion object {
        /** The cover and its padding. */
        const val HEIGHT = 136f
        private const val PAD = 12f
        private const val GAP = 16f
        private const val COVER = HEIGHT - 2 * PAD
        private const val DISC = 40f
        private const val PROGRESS = 3f
        private const val PROGRESS_TRACK = 0.14f
        private const val TICK_MS = 1000L

        private fun withAlpha(color: Int, alpha: Float): Int =
            (color and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)
    }
}
