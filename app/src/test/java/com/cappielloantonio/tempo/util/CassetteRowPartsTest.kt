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
        assertEquals(CassetteKitTokens.Component.Waveform.box, dimen("kit_waveform_box"))
    }

    /** The song row, the artist row, the playlist row and the record row are one geometry: the kit's TrackRow. */
    @Test
    fun everyRowStandsOnTheKitsTrackRow() {
        for (part in listOf("item_track_row", "item_artist_row", "item_playlist_row", "item_record_row")) {
            val x = layout(part)
            assertTrue(part, "android:minHeight=\"@dimen/kit_track_row_height\"" in x)
            assertTrue(part, "android:paddingStart=\"@dimen/kit_track_row_side\"" in x)
            assertTrue(part, "android:paddingEnd=\"@dimen/kit_track_row_side\"" in x)
            assertTrue(part, "android:layout_width=\"@dimen/kit_track_row_art\"" in x)
            assertTrue(part, "android:layout_height=\"@dimen/kit_track_row_art\"" in x)
            assertTrue(part, "android:layout_marginStart=\"@dimen/kit_track_row_lead\"" in x)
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
        assertTrue("android:layout_width=\"@dimen/kit_waveform_box\"" in song)
        assertTrue("@layout/item_group_label" in song)
        // an artist is always a circle, never a letter (D46); a record's or a playlist's cover takes the kit's row corner
        assertTrue("ShapeAppearance.Material3.Corner.Full" in layout("item_artist_row"))
        for (part in listOf("item_track_row", "item_playlist_row", "item_record_row")) {
            assertTrue(part, "@style/CassetteArtworkRow" in layout(part))
        }
        assertTrue("MaterialCheckBox" in layout("item_playlist_row"))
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
    }

    /** LetterHead and GroupLabel are one drawing: the heading's group level at the row's side, the heading's room. */
    @Test
    fun theLetterAndTheDiscLabelAreOneDrawing() {
        val g = style("values/typography.xml", "Cassette.GroupLabel")
        assertEquals("@dimen/kit_track_row_side", g["android:paddingStart"])
        assertEquals("@dimen/kit_heading_top", g["android:paddingTop"])
        assertEquals("@dimen/kit_heading_bottom", g["android:paddingBottom"])
        assertTrue(Regex("""<style name="Cassette.GroupLabel" parent="Cassette.Role.SectionLabel">""")
            .containsMatchIn(File(res, "values/typography.xml").readText()))
        for (part in listOf("item_letter_head", "item_group_label")) {
            assertTrue(part, "style=\"@style/Cassette.GroupLabel\"" in layout(part))
        }
        val genre = layout("item_genre_tile")
        assertTrue("@style/Cassette.GenreTile.Name" in genre)
        val tiles = File(java, "ui/adapter/CassetteGenreTileAdapter.java").readText()
        assertTrue("R.dimen.kit_radius_genre_tile" in tiles && "R.color.cs_tile_ring" in tiles)
    }

    /** Tempo's rows are gone, and nothing reaches for them. */
    @Test
    fun theOldRowsAreGone() {
        val old = listOf(
            "item_horizontal_track", "item_player_queue_song", "item_library_artist_row", "item_horizontal_playlist",
            "item_horizontal_playlist_dialog", "item_horizontal_playlist_dialog_track", "item_phone_album", "item_library_letter",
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

    @Test
    fun whatLeadsAndEndsASongRow() {
        assertEquals(CassetteRows.Lead.ART, CassetteRows.lead(showArt = true, ranked = false))
        assertEquals(CassetteRows.Lead.NUMBER, CassetteRows.lead(showArt = false, ranked = false))
        assertEquals(CassetteRows.Lead.RANK, CassetteRows.lead(showArt = true, ranked = true))
        // the waveform takes the length's place on the song playing, ranked or not
        assertEquals(CassetteRows.End.WAVEFORM, CassetteRows.end(playing = true, durationSeconds = 241, ranked = false))
        assertEquals(CassetteRows.End.WAVEFORM, CassetteRows.end(playing = true, durationSeconds = 241, ranked = true))
        assertEquals(CassetteRows.End.LENGTH, CassetteRows.end(playing = false, durationSeconds = 241, ranked = false))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(playing = false, durationSeconds = 241, ranked = true))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(playing = false, durationSeconds = 0, ranked = false))
        assertEquals(CassetteRows.End.NONE, CassetteRows.end(playing = false, durationSeconds = null, ranked = false))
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
