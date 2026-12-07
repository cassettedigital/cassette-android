package com.cappielloantonio.tempo.util

import digital.cassette.kit.CassetteKitTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android's sizes are the shared kit's, never its own (design wave 6). The kit's generator writes
 * digital/cassette/kit/CassetteKitTokens.kt and res/values{,-night}/cassette_kit.xml from
 * packages/cassette-kit/tokens.json; they are copied in together. These fail if the two copies drift
 * apart, or if a key's style or a record head's key row types a number of its own instead of reading
 * the kit's (C-rows-model: the website's rows are the model).
 */
class CassetteKitTokensTest {
    private val res = File("src/main/res")

    /** name -> raw value of every dimen, integer, colour and float item in a resource file. */
    private fun values(path: String): Map<String, String> {
        val text = File(res, path).readText()
        val out = mutableMapOf<String, String>()
        Regex("""<(dimen|color|integer) name="([a-z0-9_]+)">([^<]+)</\1>""").findAll(text)
            .forEach { out[it.groupValues[2]] = it.groupValues[3].trim() }
        Regex("""<item name="([a-z0-9_]+)" format="float" type="dimen">([^<]+)</item>""").findAll(text)
            .forEach { out[it.groupValues[1]] = it.groupValues[2].trim() }
        return out
    }

    private fun number(v: String?): Float = v!!.removeSuffix("dp").removeSuffix("sp").toFloat()

    private fun colour(v: String?): Long = ("FF" + v!!.removePrefix("#")).toLong(16)

    /** The items of one style in a resource file, by attribute name. */
    private fun style(path: String, name: String): Map<String, String> {
        val text = File(res, path).readText()
        val body = Regex("""<style name="${Regex.escape(name)}"[^>]*>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1) ?: error("no style $name in $path")
        return Regex("""<item name="([^"]+)">([^<]+)</item>""").findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    @Test
    fun keysAndCornersAreTheKits() {
        val v = values("values/cassette_kit.xml")
        val c = CassetteKitTokens.Control
        assertEquals(c.action, number(v["kit_key_action"]))
        assertEquals(c.head, number(v["kit_key_head"]))
        assertEquals(c.card, number(v["kit_key_card"]))
        assertEquals(c.chip, number(v["kit_key_chip"]))
        assertEquals(c.row, number(v["kit_key_row"]))
        assertEquals(c.player, number(v["kit_key_player"]))
        assertEquals(c.keyLetters, number(v["kit_key_letters"]))
        assertEquals(c.keyPad, number(v["kit_key_pad"]))
        assertEquals(c.keyGap, number(v["kit_key_gap"]))
        assertEquals(c.keyLetters * 1.25f, number(v["kit_key_glyph"]))
        assertEquals(c.keyTrackEm, number(v["kit_key_track"]), 0.001f)

        val r = CassetteKitTokens.Radius
        assertEquals(r.artworkTile, number(v["kit_radius_artwork_tile"]))
        assertEquals(r.artworkRow, number(v["kit_radius_artwork_row"]))
        assertEquals(r.card, number(v["kit_radius_card"]))
        assertEquals(r.panel, number(v["kit_radius_panel"]))
        assertEquals(r.litCard, number(v["kit_radius_lit_card"]))
        assertEquals(r.playerArtwork, number(v["kit_radius_player_artwork"]))
        // AND-25: the cover glow's numbers are ratios, never lengths
        assertTrue(v["kit_ambient_scale"]!!.none { it.isLetter() })
    }

    @Test
    fun coloursAreTheKitsOnBothPapers() {
        val dark = values("values-night/cassette_kit.xml")
        val light = values("values/cassette_kit.xml")
        assertEquals(CassetteKitTokens.Color.textPrimary, colour(dark["kit_text_primary"]))
        assertEquals(CassetteKitTokens.Color.surfaceBase, colour(dark["kit_surface_base"]))
        assertEquals(CassetteKitTokens.Color.accentAnswer, colour(dark["kit_accent_answer"]))
        assertEquals(CassetteKitTokens.ColorLight.textPrimary, colour(light["kit_text_primary"]))
        assertEquals(CassetteKitTokens.ColorLight.surfaceBase, colour(light["kit_surface_base"]))
        assertEquals(CassetteKitTokens.ColorLight.fillSelected, colour(light["kit_fill_selected"]))
    }

    /** A key reads its height, side room, glyph, glyph gap and letters from the kit, in the bold file. */
    @Test
    fun theKeyIsTheKits() {
        for (name in listOf("Cassette.Pill", "Cassette.Pill.Shuffle")) {
            val s = style("values/styles.xml", name)
            assertEquals(name, "@dimen/kit_key_action", s["android:minHeight"])
            assertEquals(name, "@dimen/kit_key_pad", s["android:paddingStart"])
            assertEquals(name, "@dimen/kit_key_pad", s["android:paddingEnd"])
            assertEquals(name, "@dimen/kit_key_glyph", s["iconSize"])
            assertEquals(name, "@dimen/kit_key_gap", s["iconPadding"])
            assertEquals(name, "@style/Cassette.Role.Pill", s["android:textAppearance"])
            // on the key itself: the theme's android:fontFamily outranks a text appearance (PXL-01)
            assertEquals(name, "@font/barlow_condensed_bold", s["android:fontFamily"])
        }
        val words = style("values/typography.xml", "Cassette.Role.Pill")
        assertEquals("@dimen/kit_key_letters", words["android:textSize"])
        assertEquals("@dimen/kit_key_track", words["android:letterSpacing"])
        assertEquals("@font/barlow_condensed_bold", words["android:fontFamily"])
    }

    /**
     * Every record head's keys are the one key part (CassetteKey, which holds its widest words) in the one row part.
     * The phones' stacked heads (album, playlist, mix, artist) stretch their row into equal parts (the founder,
     * 2026-12-04), and so does the station head, now centred like the iPhone's (board #1358); the left-set genre head
     * keeps its keys at their own widths. Either way the row lays the keys, never the layout: no key carries a weight
     * or a margin of its own.
     */
    @Test
    fun recordRowsAreTheWebsites() {
        // the album's and the playlist's keys are in the one record head they both draw
        val stretched = mapOf(
            "view_record_head.xml" to true, "fragment_artist_page.xml" to true,
            "fragment_genre_page.xml" to false, "fragment_station_page.xml" to true,
        )
        for ((page, stretch) in stretched) {
            val text = File(res, "layout/$page").readText()
            // a head's key is never a bare MaterialButton: it would size to its words now
            assertTrue(page, Regex("""<com\.google\.android\.material\.button\.MaterialButton\b[^>]*Cassette\.Pill""").find(text) == null)
            val keys = Regex("""<com\.cappielloantonio\.tempo\.ui\.view\.CassetteKey\b(.*?)/>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(text).map { it.groupValues[1] }.filter { "Cassette.Pill" in it }.toList()
            assertEquals(page, 2, keys.size)
            for (key in keys) {
                assertTrue(page, "android:layout_width=\"wrap_content\"" in key)
                assertTrue(page, "layout_weight" !in key)
                // the row owns the gap between its keys
                assertTrue(page, "layout_marginEnd" !in key && "layout_marginStart" !in key)
            }
            // the keys sit in the one row part, never a hand-built LinearLayout (AND-06)
            val row = Regex("""<com\.cappielloantonio\.tempo\.ui\.view\.CassettePillRow\b(.*?)</com\.cappielloantonio\.tempo\.ui\.view\.CassettePillRow>""", RegexOption.DOT_MATCHES_ALL)
                .find(text)?.groupValues?.get(1)
            assertTrue(page, row != null && keys.all { it in row })
            val opens = Regex("""<com\.cappielloantonio\.tempo\.ui\.view\.CassettePillRow\b[^>]*>""").find(text)!!.value
            assertEquals(page, stretch, "app:pillRowStretch=\"true\"" in opens)
        }
    }

    /**
     * Every key is the one key part, which holds its widest words, so no key changes width when its state does (the
     * founder, 2026-12-04): no layout draws a Cassette.Pill key as a bare MaterialButton, and a key whose words change
     * names them all (the Home computer card's three asks).
     */
    @Test
    fun everyKeyHoldsItsWidestWords() {
        val bare = Regex("""<com\.google\.android\.material\.button\.MaterialButton\b[^>]*Cassette\.Pill""")
        for (layout in File(res, "layout").listFiles()!!.filter { it.extension == "xml" }) {
            assertTrue(layout.name, bare.find(layout.readText()) == null)
        }
        val java = File(res, "../java/com/cappielloantonio/tempo")
        val home = File(java, "ui/fragment/HomeTabMusicFragment.java").readText()
        assertTrue("the computer card's key holds every ask", "homeComputerAction.holds(" in home)
        val station = File(java, "ui/fragment/StationPageFragment.java").readText()
        assertTrue("the station's Save holds Saved", Regex("""stationSave\.holds\(""").containsMatchIn(station))
        val row = File(java, "ui/view/CassettePillRow.kt").readText()
        assertTrue(
            "a record's key holds Play, Pause and Resume (board #1360)",
            "holds(R.string.cassette_play, R.string.cassette_pause, R.string.cassette_resume)" in row,
        )
        assertTrue(
            "a station's key holds Tune in and Stop, and stops with the stop glyph (board #1358)",
            "holds(R.string.cassette_tune_in, R.string.cassette_stop)" in row && "R.drawable.cs_stop_glyph" in row,
        )
    }

    /** The full player's key stops a station with the stop square, as every other station key does (board #1374). */
    @Test
    fun theFullPlayerStopsAStationWithTheStopSquare() {
        val controller = File(res, "layout/inner_fragment_player_controller.xml").readText()
        assertTrue("app:pause_icon=\"@drawable/cs_pause_or_stop_glyph\"" in controller)
        val glyph = File(res, "drawable/cs_pause_or_stop_glyph.xml").readText()
        assertTrue(Regex("""cs_pause_glyph"\s+android:maxLevel="0"""").containsMatchIn(glyph))
        assertTrue(Regex("""cs_stop_glyph"\s+android:maxLevel="1"""").containsMatchIn(glyph))
        val fragment = File(res, "../java/com/cappielloantonio/tempo/ui/fragment/PlayerControllerFragment.java").readText()
        assertTrue("key.setImageLevel(radio ? 1 : 0);" in fragment)
    }

    /** Every Settings row is the one settings row, its two voices and its edge the kit's. */
    @Test
    fun theSettingsRowIsTheKits() {
        val theme = style("values/styles.xml", "Cassette.PreferenceTheme")
        for (attr in listOf("preferenceStyle", "preferenceScreenStyle", "dialogPreferenceStyle", "switchPreferenceCompatStyle")) {
            val row = style("values/styles.xml", theme[attr]!!.removePrefix("@style/"))
            assertEquals(attr, "@layout/cassette_setting_row", row["layout"])
            assertEquals(attr, "false", row["iconSpaceReserved"])
        }
        val title = style("values/typography.xml", "Cassette.Setting.Title")
        assertEquals("@dimen/kit_type_row_title", title["android:textSize"])
        val answer = style("values/typography.xml", "Cassette.Setting.Answer")
        assertEquals("@dimen/kit_type_caption", answer["android:textSize"])
        assertEquals("@font/dm_mono", answer["android:fontFamily"])
        val row = File(res, "layout/cassette_setting_row.xml").readText()
        assertTrue("android:paddingStart=\"@dimen/kit_space_20\"" in row)
        assertTrue("android:paddingEnd=\"@dimen/kit_space_20\"" in row)
        assertTrue("@style/Cassette.Setting.Title" in row && "@style/Cassette.Setting.Answer" in row)
    }

    /** Every shaped picture wears the kit's ring (ink at the kit's tile-ring strength). */
    @Test
    fun everyPictureHasTheKitsRing() {
        assertTrue(File(res, "color/cs_tile_ring.xml").readText().contains("android:alpha=\"@dimen/kit_tile_ring\""))
        val shaped = Regex("""<com\.google\.android\.material\.imageview\.ShapeableImageView\b(.*?)/?>""", RegexOption.DOT_MATCHES_ALL)
        val layouts = File(res, "layout").listFiles()!!.filter { it.name.endsWith(".xml") }
        var seen = 0
        for (f in layouts) {
            for (m in shaped.findAll(f.readText())) {
                val view = m.groupValues[1]
                if ("shapeAppearanceOverlay" !in view) continue
                seen++
                assertTrue(f.name, "app:strokeColor=\"@color/cs_tile_ring\"" in view)
            }
        }
        assertTrue(seen > 20)
    }
    /**
     * Every section heading is the one heading (Cassette.SectionHead: the shout on the kit's heading room). A
     * shout that types its own padding is a heading drawn by hand (AND-04). Two shouts aren't section
     * headings and keep their own room: Settings' group head (cassette_setting_head) and Radio's ON NOW, the
     * first thing in its list. Up Next's UP NEXT is the one heading too since round 7b, its mode keys beside it.
     */
    @Test
    fun everySectionHeadIsTheKits() {
        val head = style("values/typography.xml", "Cassette.SectionHead")
        assertEquals("@dimen/kit_heading_top", head["android:paddingTop"])
        assertEquals("@dimen/kit_heading_bottom", head["android:paddingBottom"])
        assertEquals("@dimen/kit_heading_side", head["android:paddingStart"])
        assertEquals("@dimen/kit_heading_side", head["android:paddingEnd"])
        val own = setOf("cassette_setting_head.xml", "item_radio_on_now_heading.xml")
        val view = Regex("""<TextView\b(.*?)/?>""", RegexOption.DOT_MATCHES_ALL)
        var heads = 0
        for (f in File(res, "layout").listFiles()!!.filter { it.name.endsWith(".xml") }) {
            for (m in view.findAll(f.readText())) {
                val tv = m.groupValues[1]
                if ("@style/Cassette.SectionHead" in tv) heads++
                if ("@style/Cassette.Role.Shout" !in tv || f.name in own) continue
                assertTrue(f.name, "android:paddingTop" !in tv && "android:paddingBottom" !in tv)
            }
        }
        assertTrue(heads >= 19)
    }
    /**
     * The album and the playlist pages draw the one record head (view_record_head, the kit's Hero), and never a
     * head of their own: no glow, no page title and no keys typed into the page (RecordPageScaffold).
     */
    @Test
    fun recordPagesDrawTheOneHead() {
        val head = File(res, "layout/view_record_head.xml").readText()
        for (part in listOf("CoverGlowView", "@style/Cassette.Role.PageTitle", "CassettePillRow", "@style/Cassette.Pill.Play")) {
            assertTrue(part, part in head)
        }
        for (page in listOf("fragment_album_page.xml", "fragment_playlist_page.xml")) {
            val text = File(res, "layout/$page").readText()
            assertTrue(page, "layout=\"@layout/view_record_head\"" in text)
            for (own in listOf("CoverGlowView", "@style/Cassette.Role.PageTitle", "@style/Cassette.Pill.Play")) {
                assertTrue("$page draws its own $own", own !in text)
            }
        }
    }
    /**
     * A record's actions are one sheet (sheet_record_actions, the kit's Menu): the album sheet and the artist
     * sheet both draw it, and every sheet row (the account sheet's too) is the one row, Cassette.Sheet.Row.
     */
    @Test
    fun recordSheetsAreOneSheet() {
        val code = File("src/main/java/com/cappielloantonio/tempo/ui/fragment/bottomsheetdialog")
        for (sheet in listOf("AlbumBottomSheetDialog.java", "ArtistBottomSheetDialog.java")) {
            assertTrue(sheet, "R.layout.sheet_record_actions" in File(code, sheet).readText())
        }
        val rows = Regex("""<TextView\b(.*?)/>""", RegexOption.DOT_MATCHES_ALL)
        for (layout in listOf("sheet_record_actions.xml", "sheet_account.xml")) {
            val text = File(res, "layout/$layout").readText()
            val sheetRows = rows.findAll(text).map { it.groupValues[1] }.filter { "android:id=\"@+id/" in it && "_sheet_" in it && "name" !in it && "line" !in it && "computer" !in it }
            for (row in sheetRows) assertTrue("$layout: $row", "@style/Cassette.Sheet.Row" in row)
        }
    }
}
