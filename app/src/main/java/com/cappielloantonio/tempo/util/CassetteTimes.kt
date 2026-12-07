package com.cappielloantonio.tempo.util

/**
 * The scrubber's times (round 7b), the kit's Scrubber (`mmss` in NowPlaying.tsx:133-134): the time played at the
 * start, always (a song with no length yet reads 0:00), and the time left at the end, `-m:ss` with a plain hyphen, or
 * `–:––` (en dashes) while the song's length is unknown.
 */
object CassetteTimes {
    /** The kit's mark for a time it doesn't know: an en dash, a colon and two en dashes. */
    const val UNKNOWN = "–:––"

    /** Minutes and seconds, "m:ss" (the kit's `mmss`): 0:07, 3:41, 72:05. */
    @JvmStatic
    fun mmss(ms: Long): String {
        if (ms < 0) return UNKNOWN
        val sec = ms / 1000
        return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
    }

    /** Whether a length is known: Media3 says C.TIME_UNSET (a negative) for none, and a station has none. */
    @JvmStatic
    fun known(duration: Long): Boolean = duration > 0

    /** The time played, always: the kit's `mmss(at)`, known length or not. */
    @JvmStatic
    fun played(position: Long, duration: Long): String =
        mmss(if (known(duration)) position.coerceIn(0, duration) else position.coerceAtLeast(0))

    /** The time left with its plain hyphen ("-2:13"), or the unknown mark. */
    @JvmStatic
    fun left(position: Long, duration: Long): String =
        if (known(duration)) "-" + mmss((duration - position).coerceAtLeast(0)) else UNKNOWN
}
