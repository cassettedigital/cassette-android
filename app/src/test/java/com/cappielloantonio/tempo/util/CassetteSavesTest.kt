package com.cappielloantonio.tempo.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round Save (2026-12-05): one act saves whatever is in front of you. A song on the air is keyed the way the website
 * keys it, a library song by the id every device computes alike, the write is the contract's shape, and the cloud's
 * answer lays over the phone's copy kind by kind. The bookmark lives where it was drawn and means Save only.
 */
class CassetteSavesTest {
    private val res = File("src/main/res")
    private val java = File("src/main/java/com/cappielloantonio/tempo")

    @Test
    fun aSongOnTheAirIsKeyedAsTheWebsiteKeysIt() {
        // lib/radio/air-songs.ts: JSON.stringify([artist.trim(), title.trim()])
        assertEquals("""["Michael Kiwanuka","Just Another Moment"]""", CassetteSaves.airSongId(" Michael Kiwanuka ", "Just Another Moment"))
        assertEquals("""["AC/DC","Rock \"n\" Roll & <More>"]""", CassetteSaves.airSongId("AC/DC", "Rock \"n\" Roll & <More>"))
        assertEquals("""["Björk","Jóga"]""", CassetteSaves.airSongId("Björk", "Jóga"))
    }

    @Test
    fun aStationNamingNoSongHasNothingToSave() {
        assertNull(CassetteSaves.onAir("", "Morning Show", "kexp", "KEXP"))
        assertNull(CassetteSaves.onAir("Host", null, "kexp", "KEXP"))
        val save = CassetteSaves.onAir("Sylvan Esso", "Sledge", "the-current", "The Current")!!
        assertEquals(CassetteSaves.AIR_SONG, save.kind)
        assertEquals("station", save.source)
        assertEquals("the-current", save.stationId)
    }

    @Test
    fun aLibrarySongIsTheOwnedStoresId() {
        val save = CassetteSaves.song("Sledge", "Sylvan Esso", "OW", 244, "", "player")
        assertEquals(CassetteLocalId.compute("Sylvan Esso", "Sledge", 244), save.id)
        assertEquals("song:" + save.id, save.key)
        assertNull("a blank MusicBrainz id isn't sent", save.mbid)
    }

    @Test
    fun theWriteIsTheContractsShape() {
        val body = CassetteSaves.contractBody(CassetteSaves.onAir("Sylvan Esso", "Sledge", "the-current", "The Current", 0L)!!)
        assertEquals(setOf("kind", "id", "source"), body.keySet())
        assertEquals("air_song", body.get("kind").asString)
        assertEquals("""["Sylvan Esso","Sledge"]""", body.get("id").asString)
        val source = body.getAsJsonObject("source")
        assertEquals("station", source.get("kind").asString)
        assertEquals("the-current", source.get("stationId").asString)
        assertEquals("The Current", source.get("label").asString)
        assertEquals("1970-01-01T00:00:00Z", source.get("at").asString)
    }

    @Test
    fun theCloudsAnswerLaysOverThePhonesKindByKind() {
        val merged = CassetteSaves.merging(
            setOf("song", "air_song"),
            listOf("song:a", "air_song:x", "song:c"),
            listOf("record:r", "song:b", "song:a", "artist:t", "song:p"),
            setOf("song:p", "song:q"),
        )
        // records and artists stay as the phone has them; a song the cloud doesn't hold goes; a write in flight
        // keeps the phone's state
        assertEquals(listOf("record:r", "song:a", "artist:t", "song:p", "air_song:x", "song:c"), merged)
    }

    @Test
    fun theWriteGoesToTheCloudNeverTheServersStar() {
        val saves = File(java, "util/CassetteSaves.kt").readText()
        assertTrue(saves.contains("const val SAVES_ROUTE_IS_LIVE = false"))
        assertTrue(saves.contains("\"/api/saves\" to contractBody(save)"))
        val favorites = File(java, "repository/FavoriteRepository.java").readText()
        assertFalse("no Subsonic star", favorites.contains("getMediaAnnotationClient"))
        assertFalse("no cloud mirror that skips songs not downloaded", favorites.contains("mirrorCloudFavorite"))
    }

    @Test
    fun theBookmarkLivesWhereItWasDrawn() {
        for (orientation in listOf("layout", "layout-land")) {
            val player = File(res, "$orientation/inner_fragment_player_controller_layout.xml").readText()
            // Now Playing: the bookmark left of the ⋮ in the title row; the station's Save left the transport row
            val key = player.substringAfter("android:id=\"@+id/player_save\"").substringBefore("/>")
            assertTrue(orientation, key.contains("app:layout_constraintEnd_toStartOf=\"@+id/player_more_button\""))
            assertTrue(orientation, key.contains("@drawable/ic_cs_bookmark"))
            assertFalse(orientation, player.contains("player_radio_save"))
            assertEquals(orientation, 3, Regex("constraintEnd_toStartOf=\"@\\+id/player_save\"").findAll(player).count())
        }
        // the heads: the bookmark beside the ⋮
        for (menu in listOf("album_page_menu.xml", "artist_page_menu.xml")) {
            val text = File(res, "menu/$menu").readText()
            assertTrue(menu, text.indexOf("ic_cs_bookmark") in 0 until text.indexOf("ic_more_vert"))
        }
        // the notification and the car: the bookmark leads
        val session = File("src/tempo/java/com/cappielloantonio/tempo/service/MediaLibraryServiceCallback.kt").readText()
        assertTrue(session.contains("ImmutableList.of(save, shuffle, repeat, keep)"))
        assertTrue(session.contains("CUSTOM_COMMAND_SAVE = \"digital.cassette.SAVE\""))
    }

    @Test
    fun theBookmarkMeansSaveAndNothingElse() {
        val cover = File(res, "layout/inner_fragment_player_cover.xml").readText()
        assertFalse("the hidden save-queue key draws the queue", cover.contains("@drawable/ic_bookmark\""))
        assertFalse(File(res, "layout/player_header_bottom_sheet.xml").readText().contains("@drawable/ic_bookmark\""))
    }
}
