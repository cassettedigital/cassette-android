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

    /** A save as the read gives it. ([unused] kept the place of the piles' old argument, so the older tests read as written.) */
    @Suppress("UNUSED_PARAMETER")
    private fun item(kind: String, id: String, unused: String, savedAt: String = "2026-12-05T12:00:00Z", title: String? = "T",
                     artist: String? = "A", trackId: Long? = null, localId: String? = null, mbid: String? = null,
                     slug: String? = null, source: CassetteSaves.Source? = null, owned: Boolean = false) =
        CassetteSaves.Item(kind = kind, id = id, owned = owned, savedAt = savedAt, title = title, artist = artist,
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
    fun theReadIsOneListNewestFirstAndARemovedRowComesBackInItsPlace() {
        val json = """{"version":2,"total":3,"saves":[
              {"kind":"song","id":"new","owned":true,"savedAt":"2026-12-05T12:00:00Z","imageRef":null,"record":null,"fresh":null,"trackId":null},
              {"kind":"artist","id":"clinic","savedAt":"2026-12-03T12:00:00Z","title":"Clinic"},
              {"kind":"song","id":"old","owned":true,"savedAt":"2026-12-01T12:00:00Z",
               "imageRef":{"src":"https://pictures.example/c/{rung}.jpg","kind":"cover"}}]}"""
        val read = Gson().fromJson(json, CassetteSaves.Read::class.java)
        assertEquals(listOf("new", "clinic", "old"), read.saves.map { it.id })
        assertNull("a field the answer leaves out is empty, not a crash", read.saves[1].imageRef)
        assertNull("a null picture is no picture", read.saves[0].imageUrl(96))
        assertEquals("https://pictures.example/c/" + CassetteImageLadder.ladderSize(96) + ".jpg", read.saves[2].imageUrl(96))

        // only the person takes a save out; Undo puts it back by its own savedAt, not on top
        val old = read.saves[2]
        val removed = CassetteSaves.dropping(read, "old")
        assertEquals(listOf("new", "clinic"), removed.saves.map { it.id })
        val undone = CassetteSaves.inserting(removed, old)
        assertEquals("back in its own place", listOf("new", "clinic", "old"), undone.saves.map { it.id })
        assertEquals(3, undone.total)
        // Home's shelf: the newest few
        assertEquals(listOf("new", "clinic"), CassetteSaves.newest(read, 2).map { it.id })
        // the phone's copy kept from before the filters, in piles, still reads as one list
        val piled = """{"version":2,"total":2,"piles":[{"id":"hear","title":"Songs to hear again","saves":[
              {"kind":"song","id":"a","savedAt":"2026-12-01T12:00:00Z"}]},{"id":"playlist","title":"x","saves":[
              {"kind":"song","id":"b","owned":true,"savedAt":"2026-12-04T12:00:00Z"}]}]}"""
        assertEquals(listOf("b", "a"), Gson().fromJson(piled, CassetteSaves.Read::class.java).saves.map { it.id })
    }

    @Test
    fun savedShowsTheListByFactNeverBlended() {
        val read = CassetteSaves.Read(list = listOf(
            item("song", "mine", "", owned = true),
            item("song", "theirs", ""),
            item("air_song", "heard", "", owned = true),
            item("record", "pawn", "", owned = true),
            item("record", "ride", ""),
        ))
        // Yours | Not yours by owned; a radio song (and an artist) is always Not yours; a radio song counts as a song
        assertEquals(listOf("mine"), CassetteSaves.view(read, CassetteSaves.Whose.YOURS, CassetteSaves.What.SONGS).map { it.id })
        assertEquals(listOf("theirs", "heard"), CassetteSaves.view(read, CassetteSaves.Whose.NOT_YOURS, CassetteSaves.What.SONGS).map { it.id })
        assertEquals(listOf("pawn"), CassetteSaves.view(read, CassetteSaves.Whose.YOURS, CassetteSaves.What.RECORDS).map { it.id })
        assertEquals(listOf("ride"), CassetteSaves.view(read, CassetteSaves.Whose.NOT_YOURS, CassetteSaves.What.RECORDS).map { it.id })
        // Artists only under Not yours, and only when one is saved
        assertEquals(2, CassetteSaves.choices(read, CassetteSaves.Whose.NOT_YOURS).size)
        val withArtist = CassetteSaves.inserting(read, item("artist", "clinic", "", owned = true))
        assertEquals(3, CassetteSaves.choices(withArtist, CassetteSaves.Whose.NOT_YOURS).size)
        assertEquals(2, CassetteSaves.choices(withArtist, CassetteSaves.Whose.YOURS).size)
        assertEquals(listOf("clinic"), CassetteSaves.view(withArtist, CassetteSaves.Whose.NOT_YOURS, CassetteSaves.What.ARTISTS).map { it.id })
        // it opens on the last view used; the first time, Yours › Songs if any, else Not yours
        assertEquals(CassetteSaves.Whose.YOURS to CassetteSaves.What.SONGS, CassetteSaves.opening(read, null, null))
        val noneOfYours = CassetteSaves.Read(list = listOf(item("song", "theirs", "")))
        assertEquals(CassetteSaves.Whose.NOT_YOURS to CassetteSaves.What.SONGS, CassetteSaves.opening(noneOfYours, null, null))
        assertEquals(CassetteSaves.Whose.NOT_YOURS to CassetteSaves.What.RECORDS,
            CassetteSaves.opening(read, CassetteSaves.Whose.NOT_YOURS, CassetteSaves.What.RECORDS))
        assertEquals("Artists gone, Songs", CassetteSaves.Whose.NOT_YOURS to CassetteSaves.What.SONGS,
            CassetteSaves.opening(read, CassetteSaves.Whose.NOT_YOURS, CassetteSaves.What.ARTISTS))
    }

    @Test
    fun theTimeHeadersAreTheDaysInThePersonsClock() {
        val zone = TimeZone.getTimeZone("America/Chicago")
        val now = CassetteSaves.parseIso("2026-12-05T23:00:00Z")!! // Sat 5:00 pm
        fun at(iso: String) = CassetteSaves.whenOf(item("song", "x", "", savedAt = iso), now, zone)
        assertEquals(CassetteSaves.When.TODAY, at("2026-12-05T07:00:00Z")) // 1:00 am that day
        assertEquals(CassetteSaves.When.THIS_WEEK, at("2026-12-05T03:00:00Z")) // Fri 9:00 pm
        assertEquals(CassetteSaves.When.THIS_WEEK, at("2026-11-29T18:00:00Z")) // six days back
        assertEquals(CassetteSaves.When.EARLIER, at("2026-11-28T18:00:00Z"))
    }

    @Test
    fun nothingSettlesAndTheChoosersTicksAreOps() {
        // only `removed` is ever sent: Add to playlist keeps the song, Buy hands off to the browser
        val saves = File(java, "util/CassetteSaves.kt").readText()
        assertFalse(saves.contains("\"playlist\")") || saves.contains("\"bought\")"))
        assertTrue(saves.contains("delete(bearer, item.kind, item.id, \"removed\")"))
        val row = File(java, "ui/view/CassetteSavedRow.kt").readText()
        assertFalse("no settling left", row.contains("settle("))
        // a tick puts the song in as its own item, an un-tick takes exactly that item out
        val add = com.cappielloantonio.tempo.repository.PlaylistRepository.addOp("item-1", "abc", null, 5.0, "2026-12-05T00:00:00Z")
        assertEquals("add", add.get("op").asString)
        assertEquals("item-1", add.get("item_id").asString)
        assertEquals("abc", add.get("cassette_local_id").asString)
        assertFalse("no empty mbid", add.has("mbid"))
        val remove = com.cappielloantonio.tempo.repository.PlaylistRepository.removeOp("item-1")
        assertEquals(setOf("op", "item_id"), remove.keySet())
        assertEquals("remove", remove.get("op").asString)
        // the chooser ticks the playlists the song is already in
        assertTrue(row.contains("pl.items.firstOrNull { it.cassetteLocalId == localId }?.id"))
    }

    @Test
    fun savedSongsIsPinnedFirstInPlaylistsAndTheCar() {
        val lib = File(java, "ui/fragment/LibraryFragment.java").readText()
        assertTrue(lib.contains("CassetteSavedSongs.pinned("))
        assertTrue(File(java, "ui/fragment/PlaylistCatalogueFragment.java").readText().contains("CassetteSavedSongs.pinned("))
        val car = File(java, "util/CassetteCar.kt").readText()
        assertTrue(car.indexOf("PLAYLIST + CassetteSavedSongs.ID") in 0 until car.indexOf("playlists().mapNotNull"))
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
        // a narrow row shortens the name and keeps the time whole, so the two come apart
        assertEquals("The Current" to "4:19\u00A0pm", CassetteSaves.sourceParts(
            item("song", "x", "hear", source = CassetteSaves.Source(kind = "radio", label = "The Current", at = "2026-12-05T22:19:00Z")),
            now, zone, Locale.US,
        ))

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

    /** "Saved songs" shows from 15 songs, the bar a made-for-you playlist clears (made-for-you.ts MIX_MIN_SONGS). */
    @Test
    fun savedSongsShowsFromFifteen() {
        assertEquals(15, CassetteSavedSongs.MIN_SONGS)
        assertFalse(CassetteSavedSongs.shows(0))
        assertFalse(CassetteSavedSongs.shows(14))
        assertTrue(CassetteSavedSongs.shows(15))
        assertTrue(CassetteSavedSongs.shows(16))
        val car = File(java, "util/CassetteCar.kt").readText()
        assertTrue("Android Auto asks the same bar", car.contains("CassetteSavedSongs.shows(savedSongs(app).size)"))
        assertTrue(File(java, "util/CassetteSavedSongs.kt").readText().contains("if (!shows(count)) return rest"))
    }

    /** Saved is never on Home (the founder, 12-07): no shelf, no wiring. */
    @Test
    fun homeHasNoSavedShelf() {
        val home = File(res, "layout/fragment_home_tab_music.xml").readText()
        assertFalse(home.contains("home_saved"))
        assertFalse(File(java, "ui/fragment/HomeTabMusicFragment.java").readText().contains("homeSaved"))
    }

    /** Saved is one of Library's places, right after Playlists and always there; the bookmark lands on it there. */
    @Test
    fun savedIsALibraryPlace() {
        val menu = File(res, "menu/library_category_menu.xml").readText()
        val ids = Regex("""@\+id/(library_menu_[a-z]+)""").findAll(menu).map { it.groupValues[1] }.toList()
        assertEquals(ids.indexOf("library_menu_playlists") + 1, ids.indexOf("library_menu_saved"))
        val library = File(java, "ui/fragment/LibraryFragment.java").readText()
        assertTrue(Regex("""library_menu_saved\) \{[^}]*navigate\(R\.id\.savedFragment\)""").containsMatchIn(library))
        assertFalse("always shown", Regex("""library_menu_saved\)[^;]*setVisible""").containsMatchIn(library))
        assertTrue(File(java, "ui/fragment/PlayerControllerFragment.java").readText().contains("activity.openSavedInLibrary();"))
        assertTrue(File(java, "ui/activity/MainActivity.java").readText().contains("bottomNavigationView.setSelectedItemId(R.id.libraryFragment);"))
    }

    @Test
    fun savedOpensFromThePlayersBookmark() {
        assertTrue(File(res, "navigation/nav_graph.xml").readText().contains("@+id/savedFragment"))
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
        assertTrue(row.contains("val localId = item.localId ?:"))
        // P5: Create makes the playlist with the song in it (nothing settles since the founder's filters)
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
