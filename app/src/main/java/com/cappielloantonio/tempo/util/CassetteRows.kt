package com.cappielloantonio.tempo.util

/**
 * cassette: the rows' choices, kept apart from their drawing so they can be proved on the JVM (round 7a, the
 * rows). The drawing is the row parts (item_track_row and its binder CassetteTrackRow, item_artist_row,
 * item_playlist_row, item_record_row, item_letter_head, item_group_label); these say what a row shows.
 */
object CassetteRows {
    /** What leads a song row: its cover, its track number (a record's own tracklist), or a rank and a cover (MOST PLAYED). */
    enum class Lead { ART, NUMBER, RANK }

    /** What ends a song row: its length, or nothing (no length known, or a ranked row, MOST PLAYED). */
    enum class End { LENGTH, NONE }

    /** Where the playing song's waveform goes, as the website's TrackRow draws it: nowhere, the number's place, or over the cover. */
    enum class Wave { NONE, NUMBER, ART }

    @JvmStatic
    fun lead(showArt: Boolean, ranked: Boolean): Lead = when {
        ranked -> Lead.RANK
        showArt -> Lead.ART
        else -> Lead.NUMBER
    }

    /** The length stays where it is while the song plays; a ranked row (MOST PLAYED) shows none. */
    @JvmStatic
    fun end(durationSeconds: Int?, ranked: Boolean): End = when {
        ranked -> End.NONE
        durationSeconds != null && durationSeconds > 0 -> End.LENGTH
        else -> End.NONE
    }

    /**
     * The song playing shows the waveform in the number's place when its row has a number (a record's own tracklist,
     * MOST PLAYED's rank), the number hidden; a row led by its cover shows it centred over the cover, on a scrim.
     */
    @JvmStatic
    fun wave(lead: Lead, playing: Boolean): Wave = when {
        !playing -> Wave.NONE
        lead == Lead.ART -> Wave.ART
        else -> Wave.NUMBER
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
