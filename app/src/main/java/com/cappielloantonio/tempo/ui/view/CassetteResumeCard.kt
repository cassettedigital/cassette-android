package com.cappielloantonio.tempo.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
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
 * the card title's capitals (two lines, then cut); the artist in the record's ink; the song; a progress line while
 * the card knows where the song is; one disc on the cover's corner that plays the record, or pauses it while it plays.
 * No RESUME label and no mono: the card is the section.
 *
 * Two layouts while the founder picks one, as the windows build them:
 * - **A `beside`**: the cover at the card's start, the words beside it, the glass running across from the cover.
 * - **B `ground`**: the cover at the card's end, its whole height, its near edge melting into the wash over 45%.
 *
 * B is the debug preference `resumeLayout` = `ground` in the `cassette_debug` preferences; A otherwise.
 */
class CassetteResumeCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    enum class Layout { BESIDE, GROUND }

    /** The disc was pressed; [current] says whether the player holds this record now (playing or paused). */
    fun interface OnDisc {
        fun onDisc(current: Boolean)
    }

    val layout: Layout = readLayout(context)

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).roundToInt()

    private val wash = RecordWashView(context)
    private val coverHost: FrameLayout = if (layout == Layout.GROUND) MeltFrame(context, MELT) else FrameLayout(context)
    private val cover: ImageView = if (layout == Layout.GROUND) ImageView(context) else ShapeableImageView(context)
    private val name = WholeWordName(context)
    private val artist = TextView(context)
    private val song = TextView(context)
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
        when (layout) {
            Layout.BESIDE -> buildBeside()
            Layout.GROUND -> buildGround()
        }
        applyTint(CoverTint.NEUTRAL)
        setPlayback(playing = false, progress = null)
    }

    private fun buildBeside() {
        wash.coverEnd = RecordWashView.CoverEnd.START
        (cover as ShapeableImageView).apply {
            shapeAppearanceModel = ShapeAppearanceModel.builder(context, 0, R.style.CassetteArtworkTile).build()
            strokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.cs_tile_ring))
            strokeWidth = density
        }
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        coverHost.addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(coverHost, LayoutParams(dp(BESIDE_COVER), dp(BESIDE_COVER), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = dp(PAD)
        })
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            marginStart = dp(PAD + BESIDE_COVER + GAP)
            marginEnd = dp(PAD)
            topMargin = dp(PAD)
            bottomMargin = dp(PAD)
        })
        // the disc on the cover's corner, 12 in from its end and its foot
        addView(disc, LayoutParams(dp(DISC), dp(DISC), Gravity.START or Gravity.BOTTOM).apply {
            marginStart = dp(PAD + BESIDE_COVER - DISC_INSET - DISC)
            bottomMargin = dp(PAD + DISC_INSET)
        })
    }

    private fun buildGround() {
        wash.coverEnd = RecordWashView.CoverEnd.END
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        coverHost.addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(coverHost, LayoutParams(dp(HEIGHT), LayoutParams.MATCH_PARENT, Gravity.END))
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            marginStart = dp(PAD)
            marginEnd = dp(HEIGHT + GROUND_COVER_GAP)
            topMargin = dp(PAD)
            bottomMargin = dp(PAD)
        })
        addView(disc, LayoutParams(dp(DISC), dp(DISC), Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = dp(DISC_INSET)
            bottomMargin = dp(DISC_INSET)
        })
    }

    private fun buildWords() {
        words.orientation = LinearLayout.VERTICAL
        // the words sit at the foot and grow up; a two-line name may take a little of the room above them
        words.gravity = Gravity.BOTTOM
        words.clipChildren = false
        words.clipToPadding = false

        TextViewCompat.setTextAppearance(name, R.style.Cassette_Role_CardTitle)
        name.includeFontPadding = false
        name.maxLines = 2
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

        // the song: the mini player's title role, the reading face, never mono
        TextViewCompat.setTextAppearance(song, R.style.Cassette_Role_TileLabel)
        song.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.kit_type_mini_title))
        song.setTextColor(ContextCompat.getColor(context, R.color.cs_ink2))
        song.includeFontPadding = false
        song.maxLines = 1
        song.ellipsize = TextUtils.TruncateAt.END
        words.addView(song, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4f)
        })

        // the progress: the track at 14% of the ink, the played part in the record's ink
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
            topMargin = dp(10f)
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
     * The record: its name, artist and the song to resume; [savedMs] of [durationMs] is where that song stopped, the
     * progress line's stand-in while the player holds another record or none.
     */
    fun show(
        recordName: String,
        artistName: String?,
        songName: String?,
        coverArtId: String?,
        albumId: String?,
        savedMs: Long,
        durationMs: Long,
    ) {
        name.setName(recordName.uppercase(Locale.getDefault()))
        artist.text = artistName.orEmpty()
        artist.visibility = if (artistName.isNullOrEmpty()) GONE else VISIBLE
        song.text = songName.orEmpty()
        song.visibility = if (songName.isNullOrEmpty()) GONE else VISIBLE
        contentDescription = listOfNotNull(
            context.getString(R.string.home_resume_eyebrow) + " " + recordName,
            artistName?.takeIf { it.isNotEmpty() },
            songName?.takeIf { it.isNotEmpty() },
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
        coverHost.translationY = dp(8f).toFloat()
        coverHost.scaleX = 0.985f
        coverHost.scaleY = 0.985f
        coverHost.animate()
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
        track.visibility = if (progress == null) GONE else VISIBLE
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

    /** B: the cover's near edge, transparent to opaque over the first [share] of its width. */
    private class MeltFrame(context: Context, private val share: Float) : FrameLayout(context) {
        private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        private var shaderWidth = 0

        init {
            setWillNotDraw(false)
        }

        override fun dispatchDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val layer = canvas.saveLayer(0f, 0f, w, h, null)
            super.dispatchDraw(canvas)
            if (shaderWidth != width) {
                val start = if (layoutDirection == LAYOUT_DIRECTION_RTL) w else 0f
                val end = if (layoutDirection == LAYOUT_DIRECTION_RTL) w * (1f - share) else w * share
                paint.shader = LinearGradient(start, 0f, end, 0f, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
                shaderWidth = width
            }
            canvas.drawRect(0f, 0f, w, h, paint)
            canvas.restoreToCount(layer)
        }
    }

    companion object {
        /** One height for both layouts: A's cover and its padding; B's cover is the whole height. */
        const val HEIGHT = 136f
        private const val PAD = 12f
        private const val GAP = 16f
        private const val BESIDE_COVER = HEIGHT - 2 * PAD
        private const val GROUND_COVER_GAP = 8f
        private const val MELT = 0.45f
        private const val DISC = 40f
        private const val DISC_INSET = 12f
        private const val PROGRESS = 3f
        private const val PROGRESS_TRACK = 0.14f
        private const val TICK_MS = 1000L

        private fun readLayout(context: Context): Layout =
            if (context.getSharedPreferences("cassette_debug", Context.MODE_PRIVATE)
                    .getString("resumeLayout", "beside") == "ground"
            ) Layout.GROUND else Layout.BESIDE

        private fun withAlpha(color: Int, alpha: Float): Int =
            (color and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)
    }
}
