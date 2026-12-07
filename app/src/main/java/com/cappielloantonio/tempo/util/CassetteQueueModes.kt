package com.cappielloantonio.tempo.util

import androidx.annotation.StringRes
import androidx.media3.common.Player
import com.cappielloantonio.tempo.R

/**
 * Up Next's three mode keys (round 7b), the kit's QueueModes: what each shows and what TalkBack says of it. The key's
 * name stays its words ("Shuffle", "Repeat", "Keep playing"); its state is said apart, as the kit names them:
 * Shuffle on / off, Repeat off / all / this song, Keep playing on / off / waiting while repeat is on.
 */
object CassetteQueueModes {

    /** Off (the ink), on (the accent, never filled), or waiting (Keep playing while repeat holds it: faded). */
    enum class State { OFF, ON, WAITING }

    data class Mode(val state: State, @StringRes val said: Int)

    @JvmStatic
    fun shuffle(on: Boolean): Mode =
        if (on) Mode(State.ON, R.string.cassette_mode_on) else Mode(State.OFF, R.string.cassette_mode_off)

    @JvmStatic
    fun repeat(mode: Int): Mode = when (mode) {
        Player.REPEAT_MODE_OFF -> Mode(State.OFF, R.string.cassette_mode_off)
        Player.REPEAT_MODE_ALL -> Mode(State.ON, R.string.cassette_repeat_all)
        else -> Mode(State.ON, R.string.cassette_repeat_this_song)
    }

    /** Keep playing waits while repeat is on: repeat wins, and pressing it turns repeat off. */
    @JvmStatic
    fun keepPlaying(on: Boolean, repeat: Int): Mode = when {
        on && repeat != Player.REPEAT_MODE_OFF -> Mode(State.WAITING, R.string.cassette_keep_playing_waiting)
        on -> Mode(State.ON, R.string.cassette_mode_on)
        else -> Mode(State.OFF, R.string.cassette_mode_off)
    }
}
