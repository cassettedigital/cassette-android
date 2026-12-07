package com.cappielloantonio.tempo.util

import digital.cassette.kit.CassetteKitTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 7a, the rows: one part per job, used everywhere that job appears. Each row part reads the kit's sizes and
 * roles and types none of its own; the old Tempo rows are gone; and the rows' choices (what leads a song row, what
 * ends it, where a disc's label goes) hold.
 */
class CassetteRowPartsTest {
    private val res = File("src/main/res")
    private val java = File("src/main/java/com/cappielloantonio/tempo")

    private fun layout(name: String) = File(res, "layout/$name.xml").readText()

    private fun dimen(name: String): Float {
        val text = File(res, "values/cassette_kit.xml").readText()
        return Regex("""<dimen name="$name">([0-9.]+)(dp|sp)</dimen>""").find(text)!!.groupValues[1].toFloat()
    }

    private fun style(path: String, name: String): Map<String, String> {
        val text = File(res, path).readText()
        val body = Regex("""<style name="${Regex.escape(name)}"[^>]*>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1) ?: error("no style $name in $path")
        return Regex("""<item name="([^"]+)">([^<]+)</item>""").findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    private val parts = listOf(
        "item_track_row", "item_artist_row", "item_playlist_row", "item_record_row",
        "item_letter_head", "item_group_label", "item_genre_tile",
    )

    @Test
    fun theKitsRowSizesAreTheGeneratedOnes() {
        val t = CassetteKitTokens.Component.TrackRow
        assertEquals(t.height, dimen("kit_track_row_height"))
        assertEquals(t.art, dimen("kit_track_row_art"))
        assertEquals(t.lead, dimen("kit_track_row_lead"))
        assertEquals(t.artGap, dimen("kit_track_row_art_gap"))
        assertEquals(t.side, dimen("kit_track_row_side"))
        assertEquals(t.number, dimen("kit_track_row_number"))
        assertEquals(t.short, dimen("kit_track_row_short"))
        assertEquals(t.shortArt, dimen("kit_track_row_short_art"))
        assertEquals(t.gutter, dimen("kit_track_row_gutter"))
        val kit = File(res, "values/cassette_kit.xml").readText()
        val scrim = Regex("""<item name="kit_track_row_scrim_alpha" format="float" type="dimen">([0-9.]+)</item>""").find(kit)!!
        assertEquals(t.scrimAlpha, scrim.groupValues[1].toFloat())
        assertEquals(CassetteKitTokens.Component.GenreTile.height, dimen("kit_genre_tile_height"))
        assertEquals(CassetteKitTokens.Component.GenreTile.record, dimen("kit_genre_tile_record"))
        assertEquals(CassetteKitTokens.Component.Waveform.box, dimen("kit_waveform_box"))
    }

    /** The song row, the artist row, the playlist row and the record row are one geometry: the kit's TrackRow. */
    @Test
    fun everyRowStandsOnTheKitsTrackRow() {
        for (part in listOf("item_track_row", "item_artist_row", "item_playlist_row", "item_record_row")) {
            val x = layout(part)
            assertTrue(part, "android:minHeight=\"@dimen/kit_track_row_height\"" in x)
            // the leading slot starts, and the last figure ends, at the row's gutter, the headings' 20; the whole row
            // presses. The website's own padding (side, lead) is never read by a phone row.
            assertTrue(part, "android:paddingStart=\"@dimen/kit_track_row_gutter\"" in x)
            assertTrue(part, "android:paddingEnd=\"@dimen/kit_track_row_gutter\"" in x)
            assertTrue(part, "?attr/selectableItemBackground" in x)
            assertFalse(part, "kit_track_row_side" in x || "kit_track_row_lead" in x)
            assertTrue(part, "android:layout_width=\"@dimen/kit_track_row_art\"" in x)
            assertTrue(part, "android:layout_height=\"@dimen/kit_track_row_art\"" in x)
            assertTrue(part, "android:layout_marginStart=\"@dimen/kit_track_row_art_gap\"" in x)
            assertTrue(part, "@style/Cassette.Role.RowTitle" in x && "@style/Cassette.Role.Metadata" in x)
            // a picture wears the kit's ring; no row draws a line between rows or a ⋮ (D20)
            assertTrue(part, "@color/cs_tile_ring" in x)
            assertFalse(part, "ic_more_vert" in x || "divider" in x.lowercase())
            // a name is one line, cut with an ellipsis
            assertTrue(part, Regex("""android:ellipsize="end"\s+android:singleLine="true"""").findAll(x).count() >= 2)
        }
        val song = layout("item_track_row")
        assertTrue("android:layout_width=\"@dimen/kit_track_row_number\"" in song)
        assertTrue("@layout/item_group_label" in song)
        // an artist is always a circle, never a letter (D46); a record's or a playlist's cover takes the kit's row corner
        assertTrue("ShapeAppearance.Material3.Corner.Full" in layout("item_artist_row"))
        for (part in listOf("item_track_row", "item_playlist_row", "item_record_row")) {
            assertTrue(part, "@style/CassetteArtworkRow" in layout(part))
        }
        assertTrue("MaterialCheckBox" in layout("item_playlist_row"))
    }

    /**
     * The playing song's waveform goes where the website's TrackRow puts it: in the number's box on a row with a number,
     * else over the cover on the sunken paper's scrim (55%). Both at the kit's Waveform box; nothing takes the length's
     * place, which ends the row on its own.
     */
    @Test
    fun theWaveformTakesTheNumbersPlaceOrSitsOverTheCover() {
        val song = layout("item_track_row")
        fun block(id: String): String {
            val open = Regex("""<FrameLayout\s+android:id="@\+id/$id"(.*?)</FrameLayout>""", RegexOption.DOT_MATCHES_ALL)
            return open.find(song)?.groupValues?.get(1) ?: error("no $id")
        }
        val number = block("track_row_number_box")
        assertTrue("@+id/track_row_number\"" in number && "@+id/track_row_number_playing\"" in number)
        val art = block("track_row_art_box")
        assertTrue("@+id/track_row_art\"" in art && "@+id/track_row_art_scrim\"" in art && "@+id/track_row_art_playing\"" in art)
        for (wave in listOf(number, art)) {
            assertTrue(Regex("""android:layout_width="@dimen/kit_waveform_box"\s+android:layout_height="@dimen/kit_waveform_box"""").containsMatchIn(wave))
        }
        // the length is the row's last word, with no waveform beside it
        val tail = song.substringAfter("@+id/track_row_words")
        assertFalse("cs_now_playing_bars" in tail)
        val scrim = File(res, "color/cs_row_art_scrim.xml").readText()
        assertTrue("@color/kit_surface_sunken" in scrim && "android:alpha=\"@dimen/kit_track_row_scrim_alpha\"" in scrim)
        assertTrue("@dimen/kit_radius_artwork_row" in File(res, "drawable/cs_row_art_scrim.xml").readText())
    }

    /** No part types a size: everything reads the kit (a 1dp ring and a layout weight's 0dp aside). */
    @Test
    fun noRowPartTypesASize() {
        for (part in parts) {
            val typed = Regex("""="(-?[0-9.]+)(dp|sp)"""").findAll(layout(part))
                .map { it.value }.filter { it != "=\"1dp\"" && it != "=\"0dp\"" }.toList()
            assertTrue("$part types $typed", typed.isEmpty())
        }
    }

    @Test
    fun theRowsWearTheKitsRoles() {
        val title = style("values/typography.xml", "Cassette.Role.RowTitle")
        assertEquals("@dimen/kit_type_row_title", title["android:textSize"])
        assertEquals("@font/barlow_condensed_semibold", title["android:fontFamily"])
        assertEquals(CassetteKitTokens.Roles.rowTitle.size, dimen("kit_type_row_title"))
        val meta = style("values/typography.xml", "Cassette.Role.Metadata")
        assertEquals("@dimen/kit_type_metadata", meta["android:textSize"])
        assertEquals("@font/dm_mono_medium", meta["android:fontFamily"])
        assertEquals(CassetteKitTokens.Roles.metadata.size, dimen("kit_type_metadata"))
        val label = style("values/typography.xml", "Cassette.Role.SectionLabel")
        assertEquals("@dimen/kit_type_section_label", label["android:textSize"])
        assertEquals("@dimen/kit_type_section_label_tracking", label["android:letterSpacing"])
        assertEquals("true", label["android:textAllCaps"])
        assertEquals(CassetteKitTokens.Roles.sectionLabel.size, dimen("kit_type_section_label"))
        val tile = style("values/typography.xml", "Cassette.GenreTile.Name")
        assertEquals("@dimen/kit_type_tile_label", tile["android:textSize"])
        assertEquals("@font/barlow_condensed_bold", tile["android:fontFamily"])
        assertEquals(CassetteKitTokens.Roles.tileLabel.size, dimen("kit_type_tile_label"))
        // the kit's tileLabel has no capitals: a genre's name keeps its own case, as on the website and the iPhone
        assertFalse(CassetteKitTokens.Roles.tileLabel.upper)
        assertFalse("android:textAllCaps" in tile)
        // the name stops short of the tilted record, never running under it
        assertTrue("app:layout_constraintEnd_toStartOf=\"@id/genre_tile_cover\"" in layout("item_genre_tile"))
    }

    /** LetterHead and GroupLabel are one drawing: the heading's group level at the row's side, the heading's room. */
    @Test
    fun theLetterAndTheDiscLabelAreOneDrawing() {
        val g = style("values/typography.xml", "Cassette.GroupLabel")
        assertEquals("@dimen/kit_heading_side", g["android:paddingStart"])
        assertEquals("@dimen/kit_heading_side", g["android:paddingEnd"])
        // the heading's side and the rows' gutter are one edge
        assertEquals(dimen("kit_heading_side"), dimen("kit_track_row_gutter"))
        assertEquals("@dimen/kit_heading_top", g["android:paddingTop"])
        assertEquals("@dimen/kit_heading_bottom", g["android:paddingBottom"])
        assertTrue(Regex("""<style name="Cassette.GroupLabel" parent="Cassette.Role.SectionLabel">""")
            .containsMatchIn(File(res, "values/typography.xml").readText()))
        for (part in listOf("item_letter_head", "item_group_label")) {
            assertTrue(part, "style=\"@style/Cassette.GroupLabel\"" in layout(part))
        }
        val genre = layout("item_genre_tile")
        assertTrue("@style/Cassette.GenreTile.Name" in genre)
        // the name alone (no count), on the kit's tile sizes
        assertFalse("genre_tile_count" in genre)
        assertTrue("android:layout_height=\"@dimen/kit_genre_tile_height\"" in genre)
        assertTrue("android:layout_width=\"@dimen/kit_genre_tile_record\"" in genre && "android:layout_height=\"@dimen/kit_genre_tile_record\"" in genre)
        val tiles = File(java, "ui/adapter/CassetteGenreTileAdapter.java").readText()
        assertTrue("R.dimen.kit_radius_genre_tile" in tiles && "R.color.cs_tile_ring" in tiles)
    }

    /** Tempo's rows are gone, and nothing reaches for them. */
    @Test
    fun theOldRowsAreGone() {
        val old = listOf(
            "item_horizontal_track", "item_player_queue_song", "item_library_artist_row", "item_horizontal_playlist",
            "item_horizontal_playlist_dialog", "item_horizontal_playlist_dialog_track", "item_phone_album", "item_library_letter",
            "item_horizontal_album",
        )
        val sources = (File(res, "layout").listFiles()!!.toList() + java.walkTopDown().filter { it.isFile }.toList())
            .filter { it.extension in setOf("xml", "java", "kt") }
        for (name in old) {
            assertFalse(name, File(res, "layout/$name.xml").exists())
            val binding = name.split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) } + "Binding"
            val users = sources.filter {
                val t = it.readText()
                "@layout/$name\"" in t || "R.layout.$name)" in t || Regex("""\b$binding\b""").containsMatchIn(t)
            }
            assertTrue("$name still used by ${users.map { it.name }}", users.isEmpty())
        }
    }

    /** A record row's one line is the artist alone (the spec, the iPhone's BIGGEST rows), never "· n songs". */
    @Test
    fun aRecordRowsLineIsTheArtist() {
        val phone = File(java, "ui/fragment/ThisPhoneFragment.java").readText()
        assertTrue("recordRowLine.setText(artist ? a.artist : \"\")" in phone)
        assertFalse("cassette_song_count" in phone.substringAfter("class AlbumsAdapter").substringBefore("class KeptOffAdapter"))
        val list = File(java, "ui/adapter/AlbumHorizontalAdapter.java").readText()
        assertTrue("ItemRecordRowBinding" in list && "recordRowFigure.setVisibility(android.view.View.GONE)" in list)
    }

    /**
     * The binder's choices (round 7a review): a record's own tracklist is the kit's short row; MOST PLAYED's cover is the
     * row's own 48; no row reads the website's padding; the playing title takes the waveform's colour; the playlist
     * editor's rows carry no length (Up Next keeps its own); and the round's own sizes are all the kit's now.
     */
    @Test
    fun theBinderReadsTheKitOnly() {
        val binder = File(java, "ui/view/CassetteTrackRow.java").readText()
        assertTrue("R.dimen.kit_track_row_short" in binder)
        assertFalse("track_row_compact" in binder || "track_row_rank_art" in binder)
        assertFalse("kit_track_row_side" in binder || "kit_track_row_lead" in binder)
        assertTrue("b.trackRowTitle.setTextColor(title)" in binder)
        val editor = File(java, "ui/adapter/PlaylistDialogSongHorizontalAdapter.java").readText()
        assertFalse("durationSeconds" in editor)
        val queue = File(java, "ui/adapter/PlayerSongQueueAdapter.java").readText()
        assertTrue("row.durationSeconds = song.getDuration()" in queue)
        val dimens = File(res, "values/dimens.xml").readText()
        for (gone in listOf("track_row_compact", "track_row_rank_art", "genre_tile_height", "genre_tile_record")) {
            assertFalse(gone, "name=\"$gone\"" in dimens)
        }
        val library = File(java, "ui/fragment/LibraryFragment.java").readText()
        assertFalse("kit_track_row_side" in library)
    }

    @Test
    fun whatLeadsAndEndsASongRow() {
        assertEquals(CassetteRows.Lead.ART, CassetteRows.lead(showArt = true, ranked = false))
        assertEquals(CassetteRows.Lead.NUMBER, CassetteRows.lead(showArt = false, ranked = false))
        assertEquals(CassetteRows.Lead.RANK, CassetteRows.lead(showArt = true, ranked = true))
        // the length stays where it is while the song plays; MOST PLAYED shows none
        assertEquals(CassetteRows.End.LENGTH, CassetteRows.end(durationSeconds = 241, ranked = false))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(durationSeconds = 241, ranked = true))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(durationSeconds = 0, ranked = false))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(durationSeconds = null, ranked = false))
        // the waveform: the number's place on a row with a number (a tracklist, a rank), over the cover otherwise
        assertEquals(CassetteRows.Wave.NUMBER, CassetteRows.wave(CassetteRows.Lead.NUMBER, playing = true))
        assertEquals(CassetteRows.Wave.NUMBER, CassetteRows.wave(CassetteRows.Lead.RANK, playing = true))
        assertEquals(CassetteRows.Wave.ART, CassetteRows.wave(CassetteRows.Lead.ART, playing = true))
        for (lead in CassetteRows.Lead.values()) assertEquals(CassetteRows.Wave.NONE, CassetteRows.wave(lead, playing = false))
    }

    @Test
    fun aDiscsLabelOpensOnlyARealSecondDisc() {
        val two = listOf(1, 1, 2, 2)
        assertTrue(CassetteRows.spansDiscs(two))
        assertTrue(CassetteRows.opensDisc(two, 0, tracklist = true))
        assertFalse(CassetteRows.opensDisc(two, 1, tracklist = true))
        assertTrue(CassetteRows.opensDisc(two, 2, tracklist = true))
        assertFalse(CassetteRows.opensDisc(two, 3, tracklist = true))
        // a list with covers (a playlist, Search) never carries disc labels
        assertFalse(CassetteRows.opensDisc(two, 2, tracklist = false))
        // one disc, or no disc numbers at all (a rip that never had them): no "DISC 1" over a lone disc
        assertFalse(CassetteRows.opensDisc(listOf(1, 1, 1), 0, tracklist = true))
        assertFalse(CassetteRows.opensDisc(listOf(null, null), 0, tracklist = true))
        assertFalse(CassetteRows.spansDiscs(listOf(null, 1, null)))
        // a song with no number between two discs neither opens one nor breaks the next
        assertFalse(CassetteRows.opensDisc(listOf(1, null, 2), 1, tracklist = true))
        assertFalse(CassetteRows.opensDisc(two, 7, tracklist = true))
    }
}
