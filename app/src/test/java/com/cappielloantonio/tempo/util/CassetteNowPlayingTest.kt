package com.cappielloantonio.tempo.util

import androidx.media3.common.Player
import com.cappielloantonio.tempo.R
import digital.cassette.kit.CassetteKitTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Now Playing's parts (round 7b), each one part per job, its sizes the kit's: the play key, the transport, the
 * scrubber and its times, the mini player's line, Up Next's heads, mode keys and THEN card, and the chip.
 */
class CassetteNowPlayingTest {
    private val res = File("src/main/res")
    private val java = File("src/main/java/com/cappielloantonio/tempo")

    private fun layout(name: String) = File(res, "layout/$name").readText()

    /** The items of one style in a resource file, by attribute name. */
    private fun style(path: String, name: String): Map<String, String> {
        val text = File(res, path).readText()
        val body = Regex("""<style name="${Regex.escape(name)}"[^>]*>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1) ?: error("no style $name in $path")
        return Regex("""<item name="([^"]+)">([^<]+)</item>""").findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    /** The views of a class in a layout, by their attributes. */
    private fun views(text: String, cls: String): List<String> =
        Regex("""<${Regex.escape(cls)}\b(.*?)/?>""", RegexOption.DOT_MATCHES_ALL).findAll(text).map { it.groupValues[1] }.toList()

    private val playKey = "com.cappielloantonio.tempo.ui.view.CassettePlayKey"

    /** Each job's face is the kit's step, its box at least the kit's hit, and its glyph the face times the kit's ratio. */
    @Test
    fun eachPlayKeyJobReadsTheKit() {
        val c = CassetteKitTokens.Control
        val disc = CassetteKitTokens.Component.PlayDisc
        val ratio = disc.glyphRatio
        assertEquals(0.44f, ratio)
        // the glyphs the spec names: 34 at the player's 78, 18 at the card's 40, 15 at the row's 34
        assertEquals(34, CassettePlayKeys.glyphDp(c.player, ratio))
        assertEquals(18, CassettePlayKeys.glyphDp(c.card, ratio))
        assertEquals(15, CassettePlayKeys.glyphDp(c.row, ratio))
        // the 78 is its own hit; the 40 and the 34 take the kit's 44
        assertEquals(78f, CassettePlayKeys.boxDp(c.player, disc.hit))
        assertEquals(44f, CassettePlayKeys.boxDp(c.card, disc.hit))
        assertEquals(44f, CassettePlayKeys.boxDp(c.row, disc.hit))
        // the part reads every number from the kit, and types none
        val key = File(java, "ui/view/CassettePlayKey.kt").readText()
        for (dimen in listOf("kit_key_player", "kit_key_card", "kit_key_row", "kit_play_disc_hit", "kit_play_disc_glyph_ratio")) {
            assertTrue(dimen, "R.dimen.$dimen" in key)
        }
        // the website disc's press and shadow, typed once, in the part's numbers
        assertEquals(0.94f, CassettePlayKeys.PRESSED)
        assertEquals(4f, CassettePlayKeys.SHADOW_Y)
        assertEquals(6f, CassettePlayKeys.SHADOW_BLUR)
        assertEquals(0.45f, CassettePlayKeys.SHADOW_ALPHA)
        // one nudge, the triangle's centre of mass on the disc's: under a point at every job
        assertTrue(CassettePlayKeys.nudgeDp(34f) < 1f && CassettePlayKeys.nudgeDp(15f) > 0f)
    }

    /** Every caller is the one key at its job, and the old drawings are gone. */
    @Test
    fun everyPlayKeyCallerIsTheOneKey() {
        val callers = mapOf(
            "inner_fragment_player_controller_layout.xml" to "player",
            "item_radio_station.xml" to "row",
            "item_cassette_record_tile.xml" to "row",
            "item_radio_on_air.xml" to "card",
            "fragment_search.xml" to "card",
        )
        for ((file, job) in callers) {
            val keys = views(layout(file), playKey)
            assertEquals(file, 1, keys.size)
            assertTrue(file, "app:playKeyJob=\"$job\"" in keys[0])
            assertFalse("$file sizes its own key", "layout_width=\"@dimen" in keys[0] || Regex("""layout_width="\d""").containsMatchIn(keys[0]))
        }
        assertTrue("Now Playing's key is still Media3's", "android:id=\"@id/exo_play_pause\"" in views(layout("inner_fragment_player_controller_layout.xml"), playKey)[0])
        assertTrue("the sideways player too", "app:playKeyJob=\"player\"" in File(res, "layout-land/inner_fragment_player_controller_layout.xml").readText())
        assertFalse("view_play_disc's drawing is gone", File(res, "layout/view_play_disc.xml").exists())
        assertFalse("the hand-drawn disc is gone", File(res, "drawable/cs_cream_disc.xml").exists())
        for (f in File(res, "layout").listFiles()!! + File(res, "layout-land").listFiles()!!) {
            assertFalse("${f.name} draws a disc by hand", "@drawable/cs_cream_disc" in f.readText())
        }
        val card = File(java, "ui/view/CassetteResumeCard.kt").readText()
        assertFalse("the resume card types its disc", "DISC" in card)
        assertTrue("the resume card's disc is the one key", "CassettePlayKey(context)" in card && "Job.CARD" in card)
    }

    /** Previous, Play and Next sit in slots spread evenly: Play stays centred whatever its neighbours show. */
    @Test
    fun theTransportKeepsPlayCentred() {
        val side = CassetteKitTokens.Component.PlayerDisc.sideKey.toInt()
        val play = CassetteKitTokens.Control.player.toInt()
        val touch = CassetteKitTokens.Control.touch.toInt()
        for (room in listOf(270, 318, 360, 412)) {
            val lefts = CassetteRowForms.evenly(room, listOf(side, play, side))
            assertEquals("Play centred at $room", room / 2f, lefts[1] + play / 2f, 1f)
            // a podcast's two end slots come and go together, its skip keys at the touch, and Play stays put
            val podcast = CassetteRowForms.evenly(room, listOf(touch, touch, play, touch, touch))
            assertEquals("Play centred in a podcast at $room", room / 2f, podcast[2] + play / 2f, 1f)
        }
        // across 318dp's whole width, Previous's 56 stands 32 clear of the 78 disc; a podcast's five keys all fit
        val at318 = CassetteRowForms.evenly(318, listOf(side, play, side))
        assertEquals(32, at318[1] - (at318[0] + side))
        val pod318 = CassetteRowForms.evenly(318, listOf(touch, touch, play, touch, touch))
        assertTrue("five keys fit 318", pod318[0] >= 0 && pod318[4] + touch <= 318)
        assertTrue("a skip key stands clear of the disc", pod318[2] - (pod318[1] + touch) >= 6)
        // the keys Media3 hides (Previous and Next on a station) hide inside their slot, which keeps its room
        val text = layout("inner_fragment_player_controller_layout.xml")
        val land = File(res, "layout-land/inner_fragment_player_controller_layout.xml").readText()
        for (t in listOf(text, land)) {
            assertTrue("app:pillRowForm=\"transport\"" in t)
            val row = t.substringAfter("android:id=\"@+id/player_transport\"").substringBefore(">")
            assertFalse("the transport spans the whole width", "layout_margin" in row)
            val back = t.substringAfter("android:id=\"@+id/player_transport_back\"").substringBefore("</FrameLayout>")
            val on = t.substringAfter("android:id=\"@+id/player_transport_on\"").substringBefore("</FrameLayout>")
            assertTrue("android:layout_width=\"@dimen/kit_player_disc_side_key\"" in back && "@+id/exo_prev" in back && "@+id/exo_rew" in back)
            assertTrue("android:layout_width=\"@dimen/kit_player_disc_side_key\"" in on && "@+id/exo_next" in on && "@+id/exo_ffwd" in on && "@+id/player_radio_album" in on)
            assertFalse("the placeholder Views are gone", "placeholder_view" in t || "player_play_pause_placeholder_view" in t)
            assertTrue("the seek on key has words", Regex("""@\+id/exo_ffwd"[^>]*contentDescription""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(on))
        }
        // the side key reads the kit's 56 box and 28 glyph, and Media3 fades a disabled key to the kit's 0.4
        val key = File(java, "ui/view/CassetteTransportKey.kt").readText()
        assertTrue("R.dimen.kit_player_disc_side_key" in key && "R.dimen.kit_player_disc_side)" in key)
        // the skip keys are the same key at a smaller job: the kit's control glyph, 17, in the same 56 box (12-07)
        assertTrue("SKIP(R.dimen.cs_control_touch, R.dimen.kit_icon_size_control)" in key)
        assertTrue("SIDE(R.dimen.kit_player_disc_side_key, R.dimen.kit_player_disc_side)" in key)
        val touchDimen = Regex("""<dimen name="cs_control_touch">(\d+)dp</dimen>""").find(File(res, "values/dimens.xml").readText())!!
        assertEquals(CassetteKitTokens.Control.touch, touchDimen.groupValues[1].toFloat())
        assertTrue("a podcast's slots take the touch", "R.dimen.cs_control_touch : R.dimen.kit_player_disc_side_key" in File(java, "ui/fragment/PlayerControllerFragment.java").readText())
        assertEquals(17f, CassetteKitTokens.IconSize.control)
        for (t in listOf(text, land)) {
            for (id in listOf("exo_rew", "exo_ffwd")) {
                val k = t.substringAfter("android:id=\"@+id/$id\"").substringBefore("/>")
                assertTrue(id, "app:transportKeyJob=\"skip\"" in k)
            }
            for (id in listOf("exo_prev", "exo_next", "player_radio_album")) {
                assertFalse(id, "transportKeyJob" in t.substringAfter("android:id=\"@+id/$id\"").substringBefore("/>"))
            }
        }
        val fade = Regex("""exo_media_button_opacity_percentage_disabled">(\d+)<""").find(File(res, "values/cassette_player.xml").readText())!!
        assertEquals((CassetteKitTokens.Opacity.disabled * 100).toInt(), fade.groupValues[1].toInt())
    }

    /** The scrubber and the mini player's line read the kit's Scrubber and MiniScrubber. */
    @Test
    fun theScrubbersReadTheKit() {
        val s = style("values/styles.xml", "Cassette.Scrubber")
        assertEquals("@dimen/kit_scrubber_track", s["bar_height"])
        for (dot in listOf("scrubber_enabled_size", "scrubber_disabled_size", "scrubber_dragged_size")) assertEquals(dot, "0dp", s[dot])
        val hit = Regex("""<dimen name="cs_scrubber_hit">(\d+)dp</dimen>""").find(File(res, "values/dimens.xml").readText())!!
        val kit = CassetteKitTokens.Component.Scrubber
        assertEquals(kit.track + 2 * kit.hitExtra, hit.groupValues[1].toFloat())
        assertEquals("@dimen/cs_scrubber_hit", s["touch_target_height"])
        for (t in listOf(layout("inner_fragment_player_controller_layout.xml"), File(res, "layout-land/inner_fragment_player_controller_layout.xml").readText())) {
            assertTrue("CassetteScrubber" in t && "@style/Cassette.Scrubber" in t)
            assertFalse("Media3's own times are gone", "exo_position" in t || "exo_duration" in t)
        }
        // held, the line grows 1.75 times, typed once, in the part
        assertEquals(1.75f, com.cappielloantonio.tempo.ui.view.CassetteScrubber.HELD)
        val mini = views(layout("player_header_bottom_sheet.xml"), "SeekBar").single()
        assertTrue("android:layout_height=\"@dimen/kit_mini_scrubber_track\"" in mini)
        assertTrue("android:layout_marginStart=\"@dimen/kit_mini_scrubber_inset\"" in mini && "android:layout_marginEnd=\"@dimen/kit_mini_scrubber_inset\"" in mini)
        val kitMini = File(res, "values/cassette_kit.xml").readText()
        assertTrue("<dimen name=\"kit_mini_scrubber_track\">${CassetteKitTokens.Component.MiniScrubber.track.toInt()}dp</dimen>" in kitMini)
        // the mini player's words in the kit's miniTitle and metadata roles
        val miniLayout = layout("player_header_bottom_sheet.xml")
        assertTrue("@style/Cassette.Role.MiniTitle" in miniLayout && "@style/Cassette.Role.Metadata" in miniLayout)
        assertEquals("@dimen/kit_type_mini_title", style("values/typography.xml", "Cassette.Role.MiniTitle")["android:textSize"])
    }

    /**
     * The times, in the kit's exact characters (NowPlaying.tsx:133-134): m:ss played, always; -m:ss left with a plain
     * hyphen, or en dashes on the right only while the length is unknown.
     */
    @Test
    fun theTimesAreTheKits() {
        assertEquals("0:07", CassetteTimes.played(7_400, 30_000))
        assertEquals("-0:22", CassetteTimes.left(7_400, 30_000))
        assertEquals("3:41", CassetteTimes.mmss(221_000))
        assertEquals("72:05", CassetteTimes.mmss(4_325_000))
        assertEquals("-0:00", CassetteTimes.left(31_000, 30_000))
        assertEquals("0:05", CassetteTimes.played(5_000, androidx.media3.common.C.TIME_UNSET))
        assertEquals("0:00", CassetteTimes.played(0, androidx.media3.common.C.TIME_UNSET))
        assertEquals("0:00", CassetteTimes.played(0, 0))
        assertEquals("–:––", CassetteTimes.left(5_000, androidx.media3.common.C.TIME_UNSET))
        assertEquals("–:––", CassetteTimes.left(0, 0))
        assertEquals('-', CassetteTimes.left(0, 1_000)[0])
    }

    /** The mode keys say their state apart from their name, as the kit's QueueModes names them. */
    @Test
    fun theModeKeysSayTheirState() {
        assertEquals(CassetteQueueModes.Mode(CassetteQueueModes.State.ON, R.string.cassette_mode_on), CassetteQueueModes.shuffle(true))
        assertEquals(CassetteQueueModes.Mode(CassetteQueueModes.State.OFF, R.string.cassette_mode_off), CassetteQueueModes.shuffle(false))
        assertEquals(R.string.cassette_mode_off, CassetteQueueModes.repeat(Player.REPEAT_MODE_OFF).said)
        assertEquals(R.string.cassette_repeat_all, CassetteQueueModes.repeat(Player.REPEAT_MODE_ALL).said)
        assertEquals(R.string.cassette_repeat_this_song, CassetteQueueModes.repeat(Player.REPEAT_MODE_ONE).said)
        assertEquals(CassetteQueueModes.State.ON, CassetteQueueModes.repeat(Player.REPEAT_MODE_ONE).state)
        assertEquals(
            CassetteQueueModes.Mode(CassetteQueueModes.State.WAITING, R.string.cassette_keep_playing_waiting),
            CassetteQueueModes.keepPlaying(true, Player.REPEAT_MODE_ALL),
        )
        assertEquals(CassetteQueueModes.State.ON, CassetteQueueModes.keepPlaying(true, Player.REPEAT_MODE_OFF).state)
        assertEquals(CassetteQueueModes.State.OFF, CassetteQueueModes.keepPlaying(false, Player.REPEAT_MODE_ONE).state)
        val words = File(res, "values/strings.xml").readText()
        for ((name, said) in listOf("cassette_mode_on" to "On", "cassette_mode_off" to "Off", "cassette_repeat_all" to "All",
            "cassette_repeat_this_song" to "This song", "cassette_keep_playing_waiting" to "Waiting while repeat is on")) {
            assertTrue(name, "<string name=\"$name\">$said</string>" in words)
        }
        // the three keys sit in a key row's toolbar form, each the one mode key at the kit's touch and row glyph
        val queue = layout("inner_fragment_player_queue.xml")
        assertTrue("app:pillRowForm=\"toolbar\"" in queue)
        assertEquals(3, views(queue, "com.cappielloantonio.tempo.ui.view.CassetteModeKey").size)
        val key = File(java, "ui/view/CassetteModeKey.kt").readText()
        assertTrue("CassetteKitTokens.Control.touch" in key && "R.dimen.kit_icon_size_row" in key && "R.dimen.kit_opacity_disabled" in key)
        assertTrue("ViewCompat.setStateDescription" in key)
        val row = File(java, "ui/view/CassettePillRow.kt").readText()
        assertTrue("R.dimen.kit_space_xs" in row)
    }

    /** UP NEXT and THEN are the one section head, at the heading's side over the rows' pictures. */
    @Test
    fun theUpNextHeadsSitAtTheHeadingSide() {
        assertEquals(CassetteKitTokens.Component.Heading.side, CassetteKitTokens.Component.TrackRow.gutter)
        val head = style("values/typography.xml", "Cassette.SectionHead")
        assertEquals("@dimen/kit_heading_side", head["android:paddingStart"])
        val queue = layout("inner_fragment_player_queue.xml")
        val heads = Regex("""<TextView\b(.*?)/?>""", RegexOption.DOT_MATCHES_ALL).findAll(queue).map { it.groupValues[1] }
            .filter { "queue_heading" in it || "queue_then\"" in it }.toList()
        assertEquals(2, heads.size)
        for (h in heads) {
            assertTrue(h, "@style/Cassette.SectionHead" in h)
            assertFalse("a head types its own side", "android:paddingStart" in h || "android:paddingEnd" in h)
        }
        val section = File(java, "util/CassetteSectionHead.kt").readText()
        assertTrue("the keys end on the heading's side", "fun withKeys" in section && "R.dimen.kit_heading_side" in section)
    }

    /** The THEN card: the kit's card corner, its picture on the rows' gutter, the song row's sizes, Swap the Chip. */
    @Test
    fun theThenCardIsOnTheGutter() {
        assertEquals(14f, CassetteKitTokens.Radius.card)
        assertTrue("<corners android:radius=\"@dimen/kit_radius_card\" />" in File(res, "drawable/cs_card.xml").readText())
        val queue = layout("inner_fragment_player_queue.xml")
        val card = queue.substringAfter("android:id=\"@+id/queue_then_card\"").substringBefore("</LinearLayout>\n            </LinearLayout>")
        assertTrue("@drawable/cs_card" in card)
        assertTrue("android:layout_width=\"@dimen/kit_track_row_art\"" in card)
        assertTrue("@style/Cassette.Role.RowTitle" in card && "@style/Cassette.Role.AnswerCompact" in card)
        assertTrue("@style/Cassette.Chip" in card && "android:layout_height=\"@dimen/kit_key_chip\"" in card)
        assertFalse("the card types a margin or padding of its own", Regex("""android:(layout_margin(Start|End)?|padding)="\d""").containsMatchIn(card))
        // its edge is the gutter less its own room inside, so the picture lands on the gutter (12 + 8 = 20)
        val fragment = File(java, "ui/fragment/PlayerQueueFragment.java").readText()
        assertTrue("R.dimen.kit_track_row_gutter" in fragment && "R.dimen.kit_space_sm" in fragment)
        assertTrue("lp.setMarginStart(gutter - room);" in fragment && "setPaddingRelative(room, room, room, room)" in fragment)
        assertEquals(20f, CassetteKitTokens.Component.TrackRow.gutter)
    }

    /**
     * Previous and Next draw the kit's own transport marks and the seek keys their circular arrows, each cut to its own
     * bounds so it fills its key's glyph box; Media3 is given them, so it never swaps its small defaults back.
     */
    @Test
    fun theTransportMarksFillTheirKeys() {
        val controller = File(res, "layout/inner_fragment_player_controller.xml").readText()
        for ((attr, mark) in listOf("previous_icon" to "cs_mark_previous", "next_icon" to "cs_mark_next",
            "rewind_icon" to "cs_mark_seek_back", "fastforward_icon" to "cs_mark_seek_on")) {
            assertTrue(attr, "app:$attr=\"@drawable/$mark\"" in controller)
        }
        // the kit's next, as Glyph.tsx draws it for the desk's PlayerTransport
        assertTrue(File(res, "drawable/cs_mark_next.xml").readText().contains("M1.5,7.2c0,-0.9 1,-1.4 1.7,-0.9l7.3,4.8"))
        // each mark's square is its own widest side, not the 24 grid: it fills the box it is drawn in
        val side = mapOf("cs_mark_next" to 20.03f, "cs_mark_previous" to 20.03f, "cs_mark_seek_back" to 20f,
            "cs_mark_seek_on" to 20f, "cs_mark_play" to 16.16f, "cs_mark_pause" to 15f, "cs_mark_stop" to 13f)
        for ((mark, s) in side) {
            val v = Regex("""android:viewportWidth="([0-9.]+)"""").find(File(res, "drawable/$mark.xml").readText())!!
            assertEquals(mark, s, v.groupValues[1].toFloat(), 0.01f)
        }
    }

    /** The mini player's Play and Next draw their marks at the kit's row icon size, 15, in their 44 touch. */
    @Test
    fun theMiniKeysDrawAtTheRowIconSize() {
        assertEquals(15f, CassetteKitTokens.IconSize.row)
        for (d in listOf("cs_mini_play_pause", "cs_mini_play_stop", "cs_mini_next")) {
            val t = File(res, "drawable/$d.xml").readText()
            assertTrue(d, "android:width=\"@dimen/kit_icon_size_row\"" in t && "android:height=\"@dimen/kit_icon_size_row\"" in t)
            assertTrue(d, "android:gravity=\"center\"" in t && "inset" !in t)
        }
        val mini = layout("player_header_bottom_sheet.xml")
        val next = mini.substringAfter("android:id=\"@+id/player_header_next_media_button\"").substringBefore("/>")
        assertTrue("@drawable/cs_mini_next" in next && "android:scaleType=\"center\"" in next && "padding" !in next)
    }

    /** The chip reads the kit's chip step and the section label, and Search's chips are it. */
    @Test
    fun theChipReadsTheKit() {
        assertEquals(36f, CassetteKitTokens.Control.chip)
        val chip = style("values/styles.xml", "Cassette.Chip")
        assertEquals("@dimen/kit_key_chip", chip["android:minHeight"])
        assertEquals("@dimen/kit_space_md", chip["android:paddingStart"])
        assertEquals("@dimen/kit_space_md", chip["android:paddingEnd"])
        assertEquals("@style/Cassette.Role.SectionLabel", chip["android:textAppearance"])
        assertEquals("true", chip["android:textAllCaps"])
        // the role's bold file on the chip itself, since the theme's regular family wins over a text appearance
        assertEquals("@font/barlow_condensed_bold", chip["android:fontFamily"])
        val search = layout("fragment_search.xml")
        val chips = views(search, "com.google.android.material.button.MaterialButton").filter { "@style/Cassette.Chip" in it }
        assertEquals(5, chips.size)
        for (c in chips) assertTrue(c, "android:layout_height=\"@dimen/kit_key_chip\"" in c)
        for (f in File(res, "layout").listFiles()!!) {
            for (c in views(f.readText(), "com.google.android.material.button.MaterialButton").filter { "@style/Cassette.Chip" in it }) {
                assertFalse("${f.name} types a chip's height", "android:layout_height=\"36dp\"" in c)
            }
        }
    }
}
