package com.cappielloantonio.tempo.util

/**
 * cassette: the rows' choices, kept apart from their drawing so they can be proved on the JVM (round 7a, the
 * rows). The drawing is the row parts (item_track_row and its binder CassetteTrackRow, item_artist_row,
 * item_playlist_row, item_record_row, item_letter_head, item_group_label); these say what a row shows.
 */
object CassetteRows {
    /** What leads a song row: its cover, its track number (a record's own tracklist), or a rank and a cover (MOST PLAYED). */
    enum class Lead { ART, NUMBER, RANK }

    /** What ends a song row: its length, the waveform while it's the song playing, or nothing (no length known). */
    enum class End { LENGTH, WAVEFORM, NONE }

    @JvmStatic
    fun lead(showArt: Boolean, ranked: Boolean): Lead = when {
        ranked -> Lead.RANK
        showArt -> Lead.ART
        else -> Lead.NUMBER
    }

    /** The waveform takes the length's place on the song playing; a ranked row (MOST PLAYED) shows no length. */
    @JvmStatic
    fun end(playing: Boolean, durationSeconds: Int?, ranked: Boolean): End = when {
        playing -> End.WAVEFORM
        ranked -> End.NONE
        durationSeconds != null && durationSeconds > 0 -> End.LENGTH
        else -> End.NONE
    }

    /**
     * True only when a tracklist really spans more than one disc. Songs with no disc number count as one disc, the
     * common case for a rip that never carried DISCNUMBER.
     */
    @JvmStatic
    fun spansDiscs(discs: List<Int?>): Boolean {
        var seen: Int? = null
        for (d in discs) {
            if (d == null) continue
            if (seen == null) seen = d else if (seen != d) return true
        }
        return false
    }

    /**
     * Whether the song at [index] opens a disc and so carries its label (GroupLabel): only on a record's own
     * tracklist that spans discs, over its first song and wherever the disc number goes up.
     */
    @JvmStatic
    fun opensDisc(discs: List<Int?>, index: Int, tracklist: Boolean): Boolean {
        if (!tracklist || index !in discs.indices || !spansDiscs(discs)) return false
        if (index == 0) return true
        val before = discs[index - 1]
        val here = discs[index]
        return before != null && here != null && before < here
    }
}
