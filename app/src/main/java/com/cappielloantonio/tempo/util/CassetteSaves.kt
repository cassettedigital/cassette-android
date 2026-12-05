package com.cappielloantonio.tempo.util

import androidx.annotation.Keep
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.gson.GsonBuilder
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * cassette round Save (the founder, 2026-12-05; the iPhone's CassetteSaves): one act, the bookmark, saves whatever
 * is in front of you: the song you're hearing (on a station, the song on air), a record, an artist, owned or not.
 * It never asks which list. Saves are the cloud's (round-save/api-contract.md): one read, GET /api/saves?v=2, one list
 * newest first, and one write, POST / DELETE /api/saves. The phone keeps the last read, so a key answers at once and
 * the notification and the car know too. A save never stars the music server. Saved shows the list by fact, never
 * by a guessed intent (the founder, 12-05): Yours | Not yours, then Songs | Records (| Artists).
 */
object CassetteSaves {
    private const val TAG = "CassetteSaves"

    const val SONG = "song"
    const val RECORD = "record"
    const val ARTIST = "artist"

    /** A song heard on a station that we can't name yet: the song as the station gave it. */
    const val AIR_SONG = "air_song"

    // ------------------------------------------------------------------ the read

    /**
     * Everything saved, as one list. Gson fills this and the classes below by reflection, so each carries @Keep:
     * without it a release build (R8) renames or drops their fields and the read comes back empty (BUG-1000's trap).
     */
    @Keep
    data class Read(
        val version: Int = 2,
        val total: Int = 0,
        @field:SerializedName("saves") val list: List<Item>? = null,
        /** An answer (or a phone's copy) from before the filters, in piles: read as one list. */
        val piles: List<Pile>? = null,
    ) {
        /** Every save, newest first. */
        val saves: List<Item>
            get() = (list ?: piles.orEmpty().flatMap { it.saves.orEmpty() }).sortedByDescending { it.savedAt }
        val isEmpty: Boolean get() = saves.isEmpty()
    }

    /** A pile, as the read came before the filters (only ever flattened). */
    @Keep
    data class Pile(val id: String = "", val title: String = "", val saves: List<Item>? = null)

    @Keep
    data class Source(
        val kind: String? = null,
        val stationId: String? = null,
        val mark: String? = null,
        val label: String? = null,
        val at: String? = null,
    )

    @Keep
    data class RecordRef(val slug: String? = null, val title: String? = null)

    /** The image ladder's reference, as every cloud answer gives it; null when there's no picture. */
    @Keep
    data class ImageRef(val src: String? = null, val kind: String? = null)

    @Keep
    data class Fresh(val slug: String? = null, val title: String? = null, val released: String? = null, val imageRef: ImageRef? = null)

    /** One save, as the read draws it. */
    @Keep
    data class Item(
        val kind: String = SONG,
        val id: String = "",
        val owned: Boolean = false,
        val savedAt: String = "",
        val source: Source? = null,
        val title: String? = null,
        val artist: String? = null,
        val imageRef: ImageRef? = null,
        val trackId: Long? = null,
        val localId: String? = null,
        val mbid: String? = null,
        val record: RecordRef? = null,
        val slug: String? = null,
        val fresh: Fresh? = null,
        val page: String? = null,
        /** Where the row opens, as a path (W5, build review 1): opened exactly as given, never built. */
        val href: String? = null,
    ) {
        val isAirSong: Boolean get() = kind == AIR_SONG

        /**
         * The page a row's tap opens: the read's `href` (a song you don't own lands on the song, its preview one
         * press away); `page` only from a read older than `href`.
         */
        val rowPage: String? get() = href ?: page

        /** The picture's address on the image ladder, for a frame [px] across; null when there is none. */
        fun imageUrl(px: Int): String? {
            val src = imageRef?.src ?: return null
            return CassetteImageLadder.rungUrl(src, CassetteImageLadder.ladderSize(px)) ?: src
        }
    }

    // ------------------------------------------------------------------ what a save is

    /** One thing in front of you that the bookmark saves: enough to write its kind's body and find it in the read. */
    data class Save(
        val kind: String,
        /** Where it was saved: station, player, record, artist, menu, notification. */
        val source: String,
        /** The station's slug and own name, when the song was on a station. */
        val stationId: String? = null,
        val label: String? = null,
        val at: Long = System.currentTimeMillis(),
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val mbid: String? = null,
        val localId: String? = null,
        val trackId: Long? = null,
        val slug: String? = null,
    ) {
        /** Its identity on the phone while a write is in flight. */
        val key: String
            get() = when (kind) {
                SONG, AIR_SONG -> when {
                    trackId != null -> "track:$trackId"
                    localId != null -> "local:$localId"
                    else -> "song:${norm(artist)}|${norm(title)}"
                }
                RECORD -> slug?.let { "record:$it" } ?: "record:${norm(artist)}|${norm(title)}"
                else -> slug?.let { "artist:$it" } ?: "artist:${norm(artist)}"
            }
    }

    @JvmStatic
    fun norm(s: String?): String = s.orEmpty().trim().lowercase(Locale.ROOT)

    /** A song from the library, by the id every device computes alike, with its names kept as a snapshot. */
    @JvmStatic
    fun song(title: String, artist: String, album: String?, durationSeconds: Int, mbid: String?, source: String): Save =
        Save(
            kind = SONG,
            source = source,
            localId = CassetteLocalId.compute(artist, title, durationSeconds),
            mbid = mbid?.takeIf { it.isNotBlank() },
            title = title,
            artist = artist,
            album = album,
        )

    /** The song on a station: what the station names, never a guess. Null when it names no song. */
    @JvmStatic
    @JvmOverloads
    fun onAir(artist: String?, title: String?, stationId: String?, stationName: String?, at: Long = System.currentTimeMillis()): Save? {
        val a = artist?.trim().orEmpty()
        val t = title?.trim().orEmpty()
        if (a.isEmpty() || t.isEmpty()) return null
        return Save(AIR_SONG, "station", stationId, stationName, at, title = t, artist = a)
    }

    /** A record from the library, by its names (the library doesn't know the record's page). */
    @JvmStatic
    fun record(title: String?, artist: String?): Save = Save(RECORD, "record", title = title, artist = artist)

    /** An artist from the library, by name. */
    @JvmStatic
    fun artist(name: String?): Save = Save(ARTIST, "artist", artist = name)

    /**
     * What's playing, as a save: the song you're hearing, or on a station the song on air as the station names it
     * (CassetteRadioLive marks whether it named one). Null for a podcast, or a station naming only its show.
     */
    @JvmStatic
    fun playing(item: MediaItem?, source: String): Save? = playing(item?.mediaMetadata, source)

    @JvmStatic
    fun playing(meta: MediaMetadata?, source: String): Save? {
        val extras = meta?.extras ?: return null
        return when (extras.getString("type")) {
            Constants.MEDIA_TYPE_RADIO -> {
                if (!extras.getBoolean(CassetteRadioLive.ON_AIR_SONG, false)) return null
                val slug = extras.getString(CassetteRadioLive.SLUG)
                    ?: extras.getString("id")?.takeIf { it.startsWith("cassette-radio-") }?.removePrefix("cassette-radio-")
                onAir(extras.getString("artist"), extras.getString("title"), slug, extras.getString(CassetteRadioLive.STATION))
            }
            Constants.MEDIA_TYPE_MUSIC -> {
                val title = extras.getString("title") ?: return null
                song(
                    title, extras.getString("artist").orEmpty(), extras.getString("album"),
                    extras.getInt("duration", 0), extras.getString("musicBrainzId"), source,
                )
            }
            else -> null
        }
    }

    /**
     * Whether [item] in the read is [save] (the contract's matching). A song matches the first of these it has: its
     * catalog id, its library id, its MusicBrainz id, then artist and title; so the song on air, the same song in the
     * library and the catalog's copy light one bookmark. A record or an artist matches its page, else its names.
     */
    @JvmStatic
    fun matches(save: Save, item: Item): Boolean = when (save.kind) {
        SONG, AIR_SONG -> when {
            item.kind != SONG && item.kind != AIR_SONG -> false
            save.trackId != null && item.trackId != null -> save.trackId == item.trackId
            save.localId != null && item.localId != null -> save.localId == item.localId
            save.mbid != null && item.mbid != null -> save.mbid == item.mbid
            else -> norm(save.title).isNotEmpty() && norm(save.title) == norm(item.title) && norm(save.artist) == norm(item.artist)
        }
        RECORD -> when {
            item.kind != RECORD -> false
            save.slug != null && item.slug != null -> save.slug == item.slug
            else -> norm(save.title).isNotEmpty() && norm(save.title) == norm(item.title) && norm(save.artist) == norm(item.artist)
        }
        else -> when {
            item.kind != ARTIST -> false
            save.slug != null && item.slug != null -> save.slug == item.slug
            else -> norm(save.artist).isNotEmpty() && norm(save.artist) == norm(item.title)
        }
    }

    /** The contract's source kinds: a station's song is the radio's, a page's is its own, the rest are the library's. */
    @JvmStatic
    fun contractSource(source: String): String = when (source) {
        "station" -> "radio"
        "record" -> "record"
        "artist" -> "artist"
        else -> "library"
    }

    /** The body of the cloud's one write for [save]'s kind (round-save/api-contract.md). */
    @JvmStatic
    fun contractBody(save: Save): JsonObject = JsonObject().apply {
        addProperty("kind", save.kind)
        add("source", JsonObject().apply {
            addProperty("kind", contractSource(save.source))
            addProperty("at", iso(save.at))
            save.stationId?.let { addProperty("stationId", it) }
        })
        when (save.kind) {
            SONG -> if (save.trackId != null) addProperty("id", save.trackId.toString()) else {
                if (save.localId != null) addProperty("localId", save.localId) else add("localId", JsonNull.INSTANCE)
                if (save.mbid != null) addProperty("mbid", save.mbid) else add("mbid", JsonNull.INSTANCE)
                addProperty("title", save.title)
                addProperty("artist", save.artist)
                addProperty("album", save.album)
            }
            AIR_SONG -> {
                addProperty("artist", save.artist)
                addProperty("title", save.title)
            }
            RECORD -> if (save.slug != null) addProperty("slug", save.slug) else {
                addProperty("title", save.title)
                addProperty("artist", save.artist)
            }
            else -> if (save.slug != null) addProperty("id", save.slug) else addProperty("name", save.artist)
        }
    }

    // ------------------------------------------------------------------ the words a save draws

    /**
     * The line under the title: a song's artist; "Artist · Record" for a record; "Artist · heard on KEXP" for a
     * radio song we can't name yet. An artist's new record is drawn apart (NEW).
     */
    @JvmStatic
    fun artistLine(item: Item): String? = when (item.kind) {
        RECORD -> listOfNotNull(item.artist, "Record").joinToString(" · ")
        AIR_SONG -> listOfNotNull(item.artist, item.source?.label?.let { "heard on $it" }).joinToString(" · ")
        ARTIST -> null
        else -> item.artist
    }

    /** An ISO time from the cloud ("2026-12-05T22:19:40Z", with or without its milliseconds), or null. */
    @JvmStatic
    fun parseIso(s: String?): Long? {
        if (s == null || s.length < 19) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(s.substring(0, 19))?.time
        }.getOrNull()
    }

    @JvmStatic
    fun iso(at: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(at))

    /**
     * Where it came from, in the person's own clock (the contract's words): "The Current, 4:19 pm" today; "The
     * Current, Fri 9:56 pm" or "Discover, Thu" within six days (the time only for the radio); "Discover, Nov 27"
     * before that. No label, no line. A radio song we can't name says its station in its artist line instead.
     */
    @JvmStatic
    @JvmOverloads
    fun sourceLine(item: Item, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault(),
                   locale: Locale = Locale.getDefault(), is24Hour: Boolean = false): String? =
        sourceParts(item, now, zone, locale, is24Hour)?.let { (label, time) -> if (time == null) label else "$label, $time" }

    /**
     * The source line in its two parts, the station's name and its time, so a narrow row can shorten the name with an
     * ellipsis and keep the time whole (the website's W3, 12-05). The time is null when there's none to say.
     */
    @JvmStatic
    @JvmOverloads
    fun sourceParts(item: Item, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault(),
                    locale: Locale = Locale.getDefault(), is24Hour: Boolean = false): Pair<String, String?>? {
        if (item.isAirSong) return null
        val src = item.source ?: return null
        val label = src.label?.takeIf { it.isNotEmpty() } ?: return null
        val at = parseIso(src.at) ?: parseIso(item.savedAt) ?: return label to null
        fun format(pattern: String) = SimpleDateFormat(pattern, locale).apply { timeZone = zone }.format(Date(at))
        fun dayStart(t: Long) = Calendar.getInstance(zone, locale).apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val days = Math.round((dayStart(now) - dayStart(at)) / 86_400_000.0)
        // the time holds together (no-break spaces): at a narrow width only the label gives way, never "9:56" from "pm"
        val nb = '\u00A0'
        val time = format(if (is24Hour) "H:mm" else "h:mm a").lowercase(locale).replace(' ', nb)
        return label to when {
            days == 0L -> time
            days in 1..6 -> if (src.kind == "radio") "${format("EEE")}$nb$time" else format("EEE")
            else -> format("MMM d").replace(' ', nb)
        }
    }

    // ------------------------------------------------------------------ the read on the phone

    /** [read] with [item] in its own place, newest first by savedAt (Undo puts a row back where it was). */
    @JvmStatic
    fun inserting(read: Read, item: Item): Read {
        val list = (read.saves.filter { it.id != item.id } + item).sortedByDescending { it.savedAt }
        return Read(2, list.size, list)
    }

    /** Home's shelf: the newest [count] saves. */
    @JvmStatic
    fun newest(read: Read, count: Int): List<Item> = read.saves.take(count)

    /** [read] without the save [id]. */
    @JvmStatic
    fun dropping(read: Read, id: String): Read {
        val list = read.saves.filter { it.id != id }
        return Read(2, list.size, list)
    }

    // ------------------------------------------------------------------ Saved's views, by fact

    /** The first switch: whose it is. */
    enum class Whose { YOURS, NOT_YOURS }

    /** The second switch: what it is. Artists only under Not yours. */
    enum class What { SONGS, RECORDS, ARTISTS }

    /** Yours: your own song or record. A radio song and an artist are always Not yours. */
    @JvmStatic
    fun isYours(item: Item): Boolean = item.owned && (item.kind == SONG || item.kind == RECORD)

    /** What it is: a radio song counts as a song. */
    @JvmStatic
    fun whatOf(item: Item): What = when (item.kind) {
        SONG, AIR_SONG -> What.SONGS
        RECORD -> What.RECORDS
        else -> What.ARTISTS
    }

    /** One view of the list, newest first: never blended. */
    @JvmStatic
    fun view(read: Read, whose: Whose, what: What): List<Item> =
        read.saves.filter { (isYours(it) == (whose == Whose.YOURS)) && whatOf(it) == what }

    /** The second switch's choices under [whose]: Songs and Records, and Artists under Not yours when one is saved. */
    @JvmStatic
    fun choices(read: Read, whose: Whose): List<What> =
        if (whose == Whose.NOT_YOURS && read.saves.any { whatOf(it) == What.ARTISTS }) listOf(What.SONGS, What.RECORDS, What.ARTISTS)
        else listOf(What.SONGS, What.RECORDS)

    /**
     * The view Saved opens on: the last one used ([lastWhose], [lastWhat]) while it can still be shown; the first
     * time, Yours › Songs if you have any, else Not yours › Songs.
     */
    @JvmStatic
    fun opening(read: Read, lastWhose: Whose?, lastWhat: What?): Pair<Whose, What> {
        if (lastWhose != null && lastWhat != null) {
            val what = if (lastWhat in choices(read, lastWhose)) lastWhat else What.SONGS
            return lastWhose to what
        }
        return if (view(read, Whose.YOURS, What.SONGS).isNotEmpty()) Whose.YOURS to What.SONGS else Whose.NOT_YOURS to What.SONGS
    }

    /** The time headers inside a view, from savedAt in the person's own clock. */
    enum class When { TODAY, THIS_WEEK, EARLIER }

    @JvmStatic
    @JvmOverloads
    fun whenOf(item: Item, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): When {
        val at = parseIso(item.savedAt) ?: return When.EARLIER
        fun dayStart(t: Long) = Calendar.getInstance(zone).apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val days = Math.round((dayStart(now) - dayStart(at)) / 86_400_000.0)
        return when {
            days <= 0L -> When.TODAY
            days <= 6L -> When.THIS_WEEK
            else -> When.EARLIER
        }
    }

    private const val FILE = "saves-v2.json"
    private const val OLD_FILE = "saves.json"
    private val io = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val client by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    private val gson = GsonBuilder().disableHtmlEscaping().create()
    private val live = MutableLiveData<Read>()
    @Volatile private var current: Read? = null
    /** Things with a write in flight, and what the phone says they are meanwhile. */
    private val pending: MutableMap<String, Boolean> = Collections.synchronizedMap(mutableMapOf())
    @Volatile private var lastRefresh = 0L

    /** The last read, as it changes (and whenever a write starts or ends, so every key repaints). */
    @JvmStatic
    fun saved(context: Context): LiveData<Read> {
        read(context)
        return live
    }

    /** The last read, kept on the phone so Saved and every bookmark draw at once, offline too. */
    @JvmStatic
    fun read(context: Context): Read {
        current?.let { return it }
        val app = context.applicationContext
        runCatching { File(app.filesDir, OLD_FILE).delete() } // round Save part 1's keys, from before the contract
        val kept = runCatching {
            File(app.filesDir, FILE).takeIf { it.exists() }?.readText()?.let { gson.fromJson(it, Read::class.java) }
        }.getOrNull() ?: Read()
        current = kept
        publish(kept)
        return kept
    }

    /** The save in the read that is [save], if it's saved. */
    @JvmStatic
    fun item(context: Context, save: Save?): Item? = save?.let { s -> read(context).saves.firstOrNull { matches(s, it) } }

    @JvmStatic
    fun isSaved(context: Context, save: Save?): Boolean {
        if (save == null) return false
        pending[save.key]?.let { return it }
        return item(context, save) != null
    }

    fun interface Done {
        fun done(ok: Boolean)
    }

    /** What Undo posts back: the cloud's restore body, or null when it gave none. Runs on the main thread. */
    fun interface Removed {
        fun removed(restore: JsonObject?)
    }

    /** Save or take away; every key showing it changes at once, the cloud follows. [done] runs on the main thread. */
    @JvmStatic
    fun set(context: Context, save: Save, on: Boolean, done: Done?) {
        val app = context.applicationContext
        if (isSaved(app, save) == on) return
        val key = save.key
        val existing = item(app, save)
        pending[key] = on
        publish(read(app))
        val bearer = Preferences.getCassetteBearerToken()
        io.execute {
            var ok = false
            if (bearer != null) {
                try {
                    if (on) {
                        post(bearer, contractBody(save))?.let { write(app, inserting(current ?: Read(), it)); ok = true }
                    } else if (existing != null) {
                        delete(bearer, existing.kind, existing.id, "removed")
                        write(app, dropping(current ?: Read(), existing.id))
                        ok = true
                    }
                } catch (e: Exception) {
                    // signed out, offline, or the cloud said no: the read still says how it was
                    Log.w(TAG, "save failed", e)
                }
            }
            pending.remove(key)
            publish(current ?: Read())
            fetch(app, bearer)
            main.post { done?.done(ok) }
        }
    }

    /** Flips the save; answers what it is now. */
    @JvmStatic
    fun toggle(context: Context, save: Save, done: Done?): Boolean {
        val next = !isSaved(context, save)
        set(context, save, next, done)
        return next
    }

    /**
     * Takes a save out from Saved itself (Remove from Saved, a swipe): only the person does, and nothing else settles
     * (the founder, 12-05: adding to a playlist keeps the song; buying moves it to Yours on its own). It leaves the page
     * at once; [removed] gets what Undo posts back.
     */
    @JvmStatic
    fun remove(context: Context, item: Item, removed: Removed?) {
        val app = context.applicationContext
        write(app, dropping(read(app), item.id))
        val bearer = Preferences.getCassetteBearerToken()
        io.execute {
            val restore = if (bearer == null) null else try {
                delete(bearer, item.kind, item.id, "removed")
            } catch (e: Exception) {
                Log.w(TAG, "remove failed", e)
                null
            }
            fetch(app, bearer)
            main.post { removed?.removed(restore) }
        }
    }

    /** Undo: puts a removed save back where it was (its own savedAt, so its own place in the list). */
    @JvmStatic
    fun undo(context: Context, restore: JsonObject) {
        val app = context.applicationContext
        val bearer = Preferences.getCassetteBearerToken() ?: return
        io.execute {
            try {
                post(bearer, restore)?.let { write(app, inserting(current ?: Read(), it)) }
            } catch (e: Exception) {
                Log.w(TAG, "undo failed", e)
            }
            fetch(app, bearer)
        }
    }

    /** The cloud's read, at most every 30 seconds unless [force]. */
    @JvmStatic
    @JvmOverloads
    fun refresh(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        val bearer = Preferences.getCassetteBearerToken() ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastRefresh < 30_000) return
        lastRefresh = now
        io.execute { fetch(app, bearer) }
    }

    /** Sign-out: these are the account's. */
    @JvmStatic
    fun forget(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE).delete() }
        lastRefresh = 0L
        pending.clear()
        current = Read()
        live.postValue(Read())
    }

    private fun publish(read: Read) {
        if (Looper.myLooper() == Looper.getMainLooper()) live.value = read else live.postValue(read)
    }

    private fun write(context: Context, read: Read) {
        current = read
        runCatching { File(context.filesDir, FILE).writeText(gson.toJson(read)) }
        publish(read)
    }

    // ------------------------------------------------------------------ the cloud

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** Runs on [io]: the cloud's read replaces the phone's. */
    private fun fetch(app: Context, bearer: String?) {
        if (bearer == null) return
        try {
            val req = Request.Builder().url(Cassette.BASE_URL + "/api/saves?v=2")
                .header("Authorization", "Bearer $bearer").build()
            client.newCall(req).execute().use { r ->
                if (r.code == 401) CassetteSession.cloudRefusedToken()
                val text = r.body?.string()
                if (r.isSuccessful && text != null) {
                    val fresh = gson.fromJson(text, Read::class.java) ?: return
                    lastRefresh = System.currentTimeMillis()
                    write(app, fresh)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "saves read failed", e)
        }
    }

    /** POST /api/saves: the save as the read draws it, or null when the cloud can't keep it (404, 503). */
    private fun post(bearer: String, body: JsonObject): Item? {
        val req = Request.Builder().url(Cassette.BASE_URL + "/api/saves")
            .header("Authorization", "Bearer $bearer")
            .post(body.toString().toRequestBody(JSON)).build()
        client.newCall(req).execute().use { r ->
            if (r.code == 401) CassetteSession.cloudRefusedToken()
            val text = r.body?.string()
            if (!r.isSuccessful || text == null) return null
            val save = JsonParser.parseString(text).asJsonObject.get("save")?.takeIf { it.isJsonObject } ?: return null
            return gson.fromJson(save, Item::class.java)
        }
    }

    /** DELETE /api/saves: the body that puts it back (Undo), or null when nothing was saved. */
    private fun delete(bearer: String, kind: String, id: String, reason: String): JsonObject? {
        val body = JsonObject().apply {
            addProperty("kind", kind)
            addProperty("id", id)
            addProperty("reason", reason)
        }
        val req = Request.Builder().url(Cassette.BASE_URL + "/api/saves")
            .header("Authorization", "Bearer $bearer")
            .method("DELETE", body.toString().toRequestBody(JSON)).build()
        client.newCall(req).execute().use { r ->
            if (r.code == 401) CassetteSession.cloudRefusedToken()
            val text = r.body?.string()
            if (!r.isSuccessful || text == null) throw java.io.IOException("DELETE /api/saves answered ${r.code}")
            val removed = JsonParser.parseString(text).asJsonObject.get("removed")?.takeIf { it.isJsonObject } ?: return null
            return removed.asJsonObject.get("restore")?.takeIf { it.isJsonObject }?.asJsonObject
        }
    }
}
