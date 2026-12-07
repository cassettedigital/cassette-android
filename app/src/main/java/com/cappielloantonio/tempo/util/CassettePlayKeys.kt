package com.cappielloantonio.tempo.util

import kotlin.math.roundToInt

/**
 * The play key's numbers (round 7b), the sums [com.cappielloantonio.tempo.ui.view.CassettePlayKey] draws with, kept
 * apart from the view so a test can read them.
 */
object CassettePlayKeys {

    /** What the key shows: play, pause while playing or loading, stop on a live station. */
    enum class Glyph { PLAY, PAUSE, STOP }

    /** The website's squeeze while the disc is pressed (the kit's `.disc:active .discFace`, scale 0.94). */
    const val PRESSED = 0.94f

    /** The website disc's shadow (the kit's `.discFace`, `box-shadow: 0 4px 6px rgba(0, 0, 0, 0.45)`). */
    const val SHADOW_Y = 4f
    const val SHADOW_BLUR = 6f
    const val SHADOW_ALPHA = 0.45f

    /** The glyph's side: the face times the kit's ratio, rounded (15 at 34, 18 at 40, 34 at 78). */
    fun glyphDp(face: Float, ratio: Float): Int = (face * ratio).roundToInt()

    /** The face sits centred in its box; the box is at least the hit (44), so 34 and 40 take 44 and the 78 its own. */
    fun boxDp(face: Float, hit: Float): Float = maxOf(face, hit)

    /**
     * The play triangle's one optical nudge: `cs_play_glyph`'s corners sit at x 7.2, 7.2 and 20.08 of its 24, so its
     * centre of mass is half a unit left of the box's middle. Moving it right by half of a 24th of the glyph puts that
     * centre on the disc's: 0.3 at 15, 0.4 at 18, 0.7 at 34. Pause and stop are symmetric and never move.
     */
    fun nudgeDp(glyph: Float): Float = glyph * 0.5f / 24f

    /**
     * A CSS blur (the shadow's 6) as Android's shadow layer radius in px: CSS draws a Gaussian whose sigma is half the
     * blur; Skia turns a layer radius r into sigma 0.57735r + 0.5.
     */
    fun shadowRadiusPx(blurDp: Float, density: Float): Float = maxOf(0f, (blurDp / 2f * density - 0.5f) / 0.57735f)
}
