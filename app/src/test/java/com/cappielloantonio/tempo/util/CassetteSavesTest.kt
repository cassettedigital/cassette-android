package com.cappielloantonio.tempo.util

import com.google.gson.Gson
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.TimeZone

/**
 * Round Save (2026-12-05): one act saves whatever is in front of you, on the cloud's contract
 * (round-save/api-contract.md). The bookmark finds its thing the contract's way, the write is each kind's body, the
 * read is drawn as the cloud sorts it, a settled row comes back in its own place, and the words are the contract's.
 */
class CassetteSavesTest {
    private val res = File("src/main/res")
    private val java = File("src/main/java/com/cappielloantonio/tempo")

    private fun item(kind: String, id: String, pile: String, savedAt: String = "2026-12-05T12:00:00Z", title: String? = "T",
                     artist: String? = "A", trackId: Long? = null, localId: String? = null, mbid: String? = null,
                     slug: String? = null, source: CassetteSaves.Source? = null) =
        CassetteSaves.Item(kind = kind, id = id, pile = pile, savedAt = savedAt, title = title, artist = artist,
            trackId = trackId, localId = localId, mbid = mbid, slug = slug, source = source)

    @Test
    fun aStationNamingNoSongHasNothingToSave() {
        assertNull(CassetteSaves.onAir("", "Morning Show", "kexp", "KEXP"))
        assertNull(CassetteSaves.onAir("Host", null, "kexp", "KEXP"))
        val save = CassetteSaves.onAir(" Sylvan Esso ", "Sledge", "the-current", "The Current")!!
        assertEquals(CassetteSaves.AIR_SONG, save.kind)
        assertEquals("station", save.source)
        assertEquals("the-current", save.stationId)
        assertEquals("Sylvan Esso", save.artist)
    }

    @Test
    fun aLibrarySongIsTheOwnedStoresId() {
        val save = CassetteSaves.song("Sledge", "Sylvan Esso", "OW", 244, "", "player")
        assertEquals(CassetteLocalId.compute("Sylvan Esso", "Sledge", 244), save.localId)
        assertEquals("local:" + save.localId, save.key)
        assertNull("a blank MusicBrainz id isn't sent", save.mbid)
    }

    @Test
    fun aBookmarkFindsItsThingTheContractsWay() {
        val song = CassetteSaves.song("Sledge", "Sylvan Esso", "OW", 244, "mb-1", "player")
        // its library id first: the same names under another id are another song
        assertTrue(CassetteSaves.matches(song, item("song", "1", "playlist", localId = song.localId)))
        assertFalse(CassetteSaves.matches(song, item("song", "2", "playlist", title = "Sledge", artist = "Sylvan Esso", localId = "other")))
        // then its MusicBrainz id, then artist and title, lowercased and trimmed
        assertTrue(CassetteSaves.matches(song, item("song", "3", "hear", mbid = "mb-1")))
        assertTrue(CassetteSaves.matches(song, item("song", "4", "hear", title = " sledge", artist = "SYLVAN ESSO")))
        // the song on air lights the same bookmark as the library's copy and the catalog's
        val onAir = CassetteSaves.onAir("Sylvan Esso", "Sledge", "kexp", "KEXP")!!
        assertTrue(CassetteSaves.matches(onAir, item("air_song", "5", "hear", title = "Sledge", artist = "Sylvan Esso")))
        assertTrue(CassetteSaves.matches(onAir, item("song", "6", "hear", title = "Sledge", artist = "Sylvan Esso", trackId = 9L)))
        // a record and an artist by their names when the phone knows no page; never across kinds
        assertTrue(CassetteSaves.matches(CassetteSaves.record("Ow", "Sylvan Esso"), item("record", "7", "get", title = "ow", artist = "sylvan esso")))
        assertFalse(CassetteSaves.matches(CassetteSaves.record("Ow", "Sylvan Esso"), item("song", "8", "hear", title = "Ow", artist = "Sylvan Esso")))
        assertTrue(CassetteSaves.matches(CassetteSaves.artist("Clinic"), item("artist", "9", "artists", title = "Clinic", artist = null)))
    }

    @Test
    fun theWriteIsTheContractsBodyForEachKind() {
        val song = CassetteSaves.contractBody(CassetteSaves.song("Sledge", "Sylvan Esso", "Ow", 244, null, "player").copy(at = 0L))
        assertEquals(setOf("kind", "source", "localId", "mbid", "title", "artist", "album"), song.keySet())
        assertTrue(song.get("mbid").isJsonNull)
        assertEquals("library", song.getAsJsonObject("source").get("kind").asString)
        assertEquals("1970-01-01T00:00:00Z", song.getAsJsonObject("source").get("at").asString)

        val air = CassetteSaves.contractBody(CassetteSaves.onAir("Squash Blossoms", "You Got A Way", "kexp", "KEXP", 0L)!!)
        assertEquals(setOf("kind", "source", "artist", "title"), air.keySet())
        assertEquals("radio", air.getAsJsonObject("source").get("kind").asString)
        assertEquals("kexp", air.getAsJsonObject("source").get("stationId").asString)
        assertFalse("the server fills in the label", air.getAsJsonObject("source").has("label"))

        val record = CassetteSaves.contractBody(CassetteSaves.record("Ow", "Sylvan Esso"))
        assertEquals("Ow", record.get("title").asString)
        assertEquals("record", record.getAsJsonObject("source").get("kind").asString)
        assertEquals("Clinic", CassetteSaves.contractBody(CassetteSaves.artist("Clinic")).get("name").asString)
    }

    @Test
    fun theReadIsDrawnAsTheCloudSortsItAndASettledRowComesBackInItsPlace() {
        val json = """{"version":2,"total":3,"piles":[
            {"id":"playlist","title":"Waiting for a playlist","saves":[
              {"kind":"song","id":"new","owned":true,"pile":"playlist","next":"add_to_playlist","savedAt":"2026-12-05T12:00:00Z","imageRef":null,"record":null,"fresh":null,"trackId":null},
              {"kind":"song","id":"old","owned":true,"pile":"playlist","next":"add_to_playlist","savedAt":"2026-12-01T12:00:00Z",
               "imageRef":{"src":"https://pictures.example/c/{rung}.jpg","kind":"cover"}}]},
            {"id":"artists","title":"Artists to look into","saves":[
              {"kind":"artist","id":"clinic","pile":"artists","next":"open","savedAt":"2026-12-03T12:00:00Z","title":"Clinic"}]}]}"""
        val read = Gson().fromJson(json, CassetteSaves.Read::class.java)
        assertEquals(listOf("new", "old", "clinic"), read.saves.map { it.id })
        assertNull("a field the answer leaves out is empty, not a crash", read.saves.last().imageRef)
        assertNull("a null picture is no picture", read.saves[0].imageUrl(96))
        assertEquals("https://pictures.example/c/" + CassetteImageLadder.ladderSize(96) + ".jpg", read.saves[1].imageUrl(96))

        // settling takes the row out; a pile left empty goes; Undo's save goes back by its own savedAt
        val old = read.saves[1]
        val settled = CassetteSaves.dropping(read, "old")
        assertEquals(listOf("new", "clinic"), settled.saves.map { it.id })
        val undone = CassetteSaves.inserting(settled, old)
        assertEquals("back in its own place, not on top", listOf("new", "old", "clinic"), undone.saves.map { it.id })
        assertEquals(3, undone.total)
        val noArtists = CassetteSaves.dropping(read, "clinic")
        assertEquals(listOf("playlist"), noArtists.piles!!.map { it.id })

        // a pile that wasn't there takes its place in the contract's order, with its words
        val record = item("record", "ride", "get", savedAt = "2026-12-04T12:00:00Z")
        val withRecord = CassetteSaves.inserting(read, record)
        assertEquals(listOf("playlist", "get", "artists"), withRecord.piles!!.map { it.id })
        assertEquals("Records to get", withRecord.piles!![1].title)
        // Home's shelf: the newest across every pile
        assertEquals(listOf("new", "ride", "clinic"), CassetteSaves.newest(withRecord, 3).map { it.id })
    }

    @Test
    fun aRowOpensTheReadsHrefAsGiven() {
        // W5 (build review 1): a song you don't own lands on the song, its preview one press away
        val json = """{"kind":"song","id":"11420085","owned":false,"pile":"hear","next":"buy","savedAt":"2026-12-05T22:19:40Z",
            "title":"Just Another Moment","artist":"Michael Kiwanuka","trackId":11420085,
            "record":{"slug":"fudge-2f49bef5","title":"FUDGE"},"page":"/album/fudge-2f49bef5",
            "href":"/album/fudge-2f49bef5?song=11420085&via=saved"}"""
        val item = Gson().fromJson(json, CassetteSaves.Item::class.java)
        assertEquals("opened exactly as given", "/album/fudge-2f49bef5?song=11420085&via=saved", item.rowPage)
        assertEquals("Buy and Go to Album keep the record's page", "/album/fudge-2f49bef5", item.page)
        assertEquals("a read from before href opens the page", "/album/fudge-2f49bef5", item.copy(href = null).rowPage)
        // the row's tap opens it; Buy keeps the page
        val row = File(java, "ui/view/CassetteSavedRow.kt").readText()
        assertTrue(row.contains("else -> open(item.rowPage)"))
    }

    @Test
    fun aSaveDrawsTheContractsWords() {
        val zone = TimeZone.getTimeZone("America/Chicago")
        val now = CassetteSaves.parseIso("2026-12-05T23:00:00Z")!! // Sat 5:00 pm
        // the words are what's checked; the time's own spaces don't break
        fun line(kind: String, at: String, label: String?) = CassetteSaves.sourceLine(
            item("song", "x", "hear", source = CassetteSaves.Source(kind = kind, label = label, at = at)), now, zone, Locale.US,
        )?.replace('\u00A0', ' ')
        assertEquals("The Current, 4:19\u00A0pm", CassetteSaves.sourceLine(
            item("song", "x", "hear", source = CassetteSaves.Source(kind = "radio", label = "The Current", at = "2026-12-05T22:19:00Z")),
            now, zone, Locale.US,
        ))
        assertEquals("The Current, 4:19 pm", line("radio", "2026-12-05T22:19:00Z", "The Current"))
        assertEquals("The Current, Fri 9:56 pm", line("radio", "2026-12-05T03:56:00.000Z", "The Current"))
        assertEquals("Discover, Thu", line("discover", "2026-12-03T18:00:00Z", "Discover"))
        assertEquals("Discover, Nov 27", line("discover", "2026-11-27T18:00:00Z", "Discover"))
        assertNull("no label, no line", line("library", "2026-12-05T18:00:00Z", null))

        val heard = item("air_song", "h", "hear", title = "You Got A Way", artist = "Squash Blossoms",
            source = CassetteSaves.Source(kind = "radio", stationId = "kexp", label = "KEXP"))
        assertEquals("Squash Blossoms · heard on KEXP", CassetteSaves.artistLine(heard))
        assertNull("its station is in its artist line instead", CassetteSaves.sourceLine(heard, now, zone, Locale.US))
        assertEquals("Beck · Record", CassetteSaves.artistLine(item("record", "r", "get", artist = "Beck")))
        assertNull(CassetteSaves.artistLine(item("artist", "c", "artists", artist = null)))
    }

    @Test
    fun theWriteGoesToTheCloudsOneRouteNeverTheServersStar() {
        val saves = File(java, "util/CassetteSaves.kt").readText()
        assertTrue(saves.contains("\"/api/saves?v=2\""))
        assertFalse("no store-by-store routes before the contract", saves.contains("/api/sync/favorites"))
        val favorites = File(java, "repository/FavoriteRepository.java").readText()
        assertFalse("no Subsonic star", favorites.contains("getMediaAnnotationClient"))
        assertFalse("no cloud mirror that skips songs not downloaded", favorites.contains("mirrorCloudFavorite"))
    }

    @Test
    fun savedOpensFromHomesShelfAndThePlayersBookmark() {
        assertTrue(File(res, "navigation/nav_graph.xml").readText().contains("@+id/savedFragment"))
        val home = File(res, "layout/fragment_home_tab_music.xml").readText()
        assertTrue("the shelf comes before the cloud's rows", home.indexOf("home_saved_sector") in 0 until home.indexOf("home_cloud_rows"))
        val player = File(java, "ui/fragment/PlayerControllerFragment.java").readText()
        assertTrue(player.contains("key.setOnLongClickListener"))
        assertFalse("dimmed, never disabled, so the long-press still opens Saved", player.contains("key.setEnabled(save != null)"))
    }

    @Test
    fun reviewOnesFixesHold() {
        // P1: the record and artist heads' bookmark and ⋮ wear the glass circle
        for (menu in listOf("album_page_menu.xml", "artist_page_menu.xml")) {
            assertEquals(menu, 2, Regex("@layout/view_head_glass_key").findAll(File(res, "menu/$menu").readText()).count())
        }
        assertTrue(File(res, "layout/view_head_glass_key.xml").readText().contains("@drawable/cs_glass_circle"))
        // P2: empty Saved is the title alone
        val empty = File(res, "layout/fragment_saved.xml").readText().substringAfter("@+id/saved_empty")
        assertEquals(1, Regex("<TextView").findAll(empty).count())
        // P3: the app's own words
        assertTrue(File(res, "values/strings.xml").readText().contains("<string name=\"cassette_saved_go_to_album\">Go to Album</string>"))
        // P4: your own song that isn't on this phone is never a dead tap, and goes into a playlist by the read's id
        val row = File(java, "ui/view/CassetteSavedRow.kt").readText()
        assertTrue(row.contains("cassette_saved_not_on_phone"))
        assertTrue(row.contains("dialog.savedLocalId = localId"))
        // P5: Create settles too
        assertTrue(File(java, "ui/dialog/PlaylistEditorDialog.java").readText().contains("createPlaylistWithSavedSong"))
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
