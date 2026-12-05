package com.cappielloantonio.tempo.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * cassette round Save (the founder, 2026-12-05; the iPhone's CassetteSaves): one act, the bookmark, saves whatever
 * is in front of you: the song you're hearing (on a station, the song on air), a record, an artist, owned or not.
 * It never asks which list. Saves are the cloud's; the phone keeps a copy of what's saved, newest first, so a key
 * answers at once and the notification and the car know too. A save never stars the music server.
 */
object CassetteSaves {
    private const val TAG = "CassetteSaves"

    const val SONG = "song"
    const val RECORD = "record"
    const val ARTIST = "artist"

    /** A song heard on a station that we can't name yet: the song as the station gave it (the website's air_song). */
    const val AIR_SONG = "air_song"

    /**
     * The cloud's one write for a save is POST / DELETE /api/saves {kind, id, source}, and its one read GET
     * /api/saves (round-save/api-contract.md). Until that route is live this is false and each kind goes to the
     * store that keeps it today. Turning it on is the whole switch.
     */
    const val SAVES_ROUTE_IS_LIVE = false

    /** One thing a person saves, in the shape of the cloud's one write. */
    data class Save(
        val kind: String,
        val id: String,
        /** Where it was saved: station, player, record, artist, menu, notification. */
        val source: String,
        /** The station's slug and own name, when the song was on a station. */
        val stationId: String? = null,
        val label: String? = null,
        val at: Long = System.currentTimeMillis(),
        /** What today's owned-song store keeps beside the id; /api/saves needs none of it. */
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val mbid: String? = null,
    ) {
        /** The save's identity on the phone: the same thing saved twice is one save. */
        val key: String get() = "$kind:$id"
    }

    private const val FILE = "saves.json"
    private val io = Executors.newSingleThreadExecutor()
    private val client by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    private val live = MutableLiveData<List<String>>()
    /** Keys with a write in flight: a refresh that lands meanwhile keeps their state on the phone. */
    private val pending: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    @Volatile private var lastRefresh = 0L
    private val gson = GsonBuilder().disableHtmlEscaping().create()

    // ------------------------------------------------------------------ what a save is

    /**
     * A song on the air, as the website keys it (lib/radio/air-songs.ts airSongId): the JSON of [artist, title],
     * trimmed, exactly as JavaScript writes it, so a save here and one on the station's page are the same save.
     */
    @JvmStatic
    fun airSongId(artist: String, title: String): String = gson.toJson(listOf(artist.trim(), title.trim()))

    /** A song from the library, by the id every device computes alike (the owned-song store's). */
    @JvmStatic
    fun song(title: String, artist: String, album: String?, durationSeconds: Int, mbid: String?, source: String): Save =
        Save(
            kind = SONG,
            id = CassetteLocalId.compute(artist, title, durationSeconds),
            source = source,
            title = title,
            artist = artist,
            album = album,
            mbid = mbid?.takeIf { it.isNotBlank() },
        )

    /** The song on a station: what the station names, never a guess. Null when it names no song. */
    @JvmStatic
    @JvmOverloads
    fun onAir(artist: String?, title: String?, stationId: String?, stationName: String?, at: Long = System.currentTimeMillis()): Save? {
        val a = artist?.trim().orEmpty()
        val t = title?.trim().orEmpty()
        if (a.isEmpty() || t.isEmpty()) return null
        return Save(AIR_SONG, airSongId(a, t), "station", stationId, stationName, at, title = t, artist = a)
    }

    /** A record from the library. Until /api/saves names records, the phone keeps it by the library's own id. */
    @JvmStatic
    fun record(albumId: String, title: String?, artist: String?): Save =
        Save(RECORD, albumId, "record", title = title, artist = artist)

    /** An artist from the library, by the library's own id until /api/saves names artists. */
    @JvmStatic
    fun artist(artistId: String, name: String?): Save = Save(ARTIST, artistId, "artist", artist = name)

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

    /** The body of the cloud's one write (round-save/api-contract.md). */
    @JvmStatic
    fun contractBody(save: Save): JsonObject = JsonObject().apply {
        addProperty("kind", save.kind)
        addProperty("id", save.id)
        add("source", JsonObject().apply {
            addProperty("kind", save.source)
            addProperty("at", iso(save.at))
            save.stationId?.let { addProperty("stationId", it) }
            save.label?.let { addProperty("label", it) }
        })
    }

    // ------------------------------------------------------------------ the phone's copy

    /** The saved keys, newest first, as they change. */
    @JvmStatic
    fun saved(context: Context): LiveData<List<String>> {
        if (live.value == null) live.value = read(context.applicationContext)
        return live
    }

    @JvmStatic
    fun isSaved(context: Context, save: Save?): Boolean =
        save != null && saved(context).value.orEmpty().contains(save.key)

    fun interface Done {
        fun done(ok: Boolean)
    }

    /** Save or take away at once on the phone; undone if the cloud says no. [done] runs on the main thread. */
    @JvmStatic
    fun set(context: Context, save: Save, on: Boolean, done: Done?) {
        val app = context.applicationContext
        val key = save.key
        val before = saved(app).value.orEmpty()
        if (before.contains(key) == on) return
        write(app, applying(key, on, before))
        val bearer = Preferences.getCassetteBearerToken()
        pending.add(key)
        io.execute {
            val ok = bearer != null && send(save, on, bearer)
            if (!ok) {
                // signed out, offline, or the cloud said no: back to how it was
                val now = live.value.orEmpty()
                if (now.contains(key) == on) write(app, applying(key, before.contains(key), now))
            }
            pending.remove(key)
            Handler(Looper.getMainLooper()).post { done?.done(ok) }
        }
    }

    /** Flips the save; answers what it is now. */
    @JvmStatic
    fun toggle(context: Context, save: Save, done: Done?): Boolean {
        val next = !isSaved(context, save)
        set(context, save, next, done)
        return next
    }

    /** What the cloud holds, at most every 30 seconds unless [force]: the kinds it answers for replace the phone's. */
    @JvmStatic
    @JvmOverloads
    fun refresh(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        val bearer = Preferences.getCassetteBearerToken() ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastRefresh < 30_000) return
        lastRefresh = now
        io.execute {
            try {
                val remote = readCloud(bearer) ?: return@execute
                write(app, merging(remote.first, remote.second, live.value ?: read(app), pending.toSet()))
            } catch (e: Exception) {
                Log.w(TAG, "saves read failed", e)
            }
        }
    }

    /** Sign-out: these are the account's. */
    @JvmStatic
    fun forget(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE).delete() }
        lastRefresh = 0L
        live.postValue(emptyList())
    }

    /**
     * The cloud's answer laid over the phone's: for each kind the cloud spoke for, its keys (the phone's order
     * first, then the rest); for the others, the phone's; a key with a write in flight keeps the phone's state.
     */
    @JvmStatic
    fun merging(kinds: Set<String>, remote: List<String>, local: List<String>, pending: Set<String>): List<String> {
        val theirs = remote.toSet()
        val kept = local.filter { it.substringBefore(':') !in kinds || it in theirs || it in pending }
        val have = kept.toSet()
        return kept + remote.filter { it !in have && it !in pending }
    }

    private fun applying(key: String, on: Boolean, list: List<String>): List<String> =
        if (on) listOf(key) + list.filter { it != key } else list.filter { it != key }

    private fun read(context: Context): List<String> = try {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) emptyList() else JsonParser.parseString(f.readText()).asJsonArray.map { it.asString }
    } catch (e: Exception) {
        emptyList()
    }

    private fun write(context: Context, keys: List<String>) {
        val arr = JsonArray()
        keys.forEach { arr.add(it) }
        runCatching { File(context.filesDir, FILE).writeText(arr.toString()) }
        if (Looper.myLooper() == Looper.getMainLooper()) live.value = keys else live.postValue(keys)
    }

    // ------------------------------------------------------------------ the cloud

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** The one write. Never the music server's star: saves are the cloud's. */
    private fun send(save: Save, on: Boolean, bearer: String): Boolean {
        val method = if (on) "POST" else "DELETE"
        val (path, body) = if (SAVES_ROUTE_IS_LIVE) {
            "/api/saves" to contractBody(save)
        } else when (save.kind) {
            // a song from the library: the owned-song store, by the id every device computes alike
            SONG -> "/api/sync/favorites" to JsonObject().apply {
                addProperty("cassette_local_id", save.id)
                addProperty("event_at", iso(System.currentTimeMillis()))
                if (on) {
                    addProperty("source_device", "android")
                    save.mbid?.let { addProperty("mbid", it) }
                    save.title?.let { addProperty("track_title", it) }
                    save.artist?.let { addProperty("artist_name", it) }
                    save.album?.let { addProperty("album_name", it) }
                }
            }
            AIR_SONG -> "/api/follows" to JsonObject().apply {
                addProperty("type", "air_song")
                addProperty("id", save.id)
                addProperty("source", "android")
            }
            // No store takes these from a phone before /api/saves: the shop's wishlist isn't a save (schema.ts:3434),
            // and the follow edge wants the artist's web page, which the library doesn't know. The phone keeps them
            // until the route is live.
            else -> return true
        }
        return try {
            val req = Request.Builder().url(Cassette.BASE_URL + path)
                .header("Authorization", "Bearer $bearer")
                .method(method, body.toString().toRequestBody(JSON)).build()
            client.newCall(req).execute().use { r ->
                if (r.code == 401) CassetteSession.cloudRefusedToken()
                r.isSuccessful
            }
        } catch (e: Exception) {
            Log.w(TAG, "save failed", e)
            false
        }
    }

    /**
     * What the cloud holds today, as save keys and the kinds it answered for: the library's saved songs and the
     * station songs saved before they could be named. Records and artists aren't answered for until /api/saves.
     */
    private fun readCloud(bearer: String): Pair<Set<String>, List<String>>? {
        fun get(path: String): JsonObject? {
            val req = Request.Builder().url(Cassette.BASE_URL + path).header("Authorization", "Bearer $bearer").build()
            client.newCall(req).execute().use { r ->
                if (r.code == 401) CassetteSession.cloudRefusedToken()
                val text = r.body?.string()
                return if (r.isSuccessful && text != null) JsonParser.parseString(text).asJsonObject else null
            }
        }
        val favorites = get("/api/sync/favorites") ?: return null
        val kinds = mutableSetOf(SONG)
        val keys = favorites.getAsJsonArray("favorites")?.mapNotNull {
            it.asJsonObject.get("cassette_local_id")?.asString?.let { id -> "$SONG:$id" }
        }.orEmpty().toMutableList()
        val air = get("/api/radio/saved-songs")
        if (air?.get("signedIn")?.asBoolean == true) {
            kinds.add(AIR_SONG)
            air.getAsJsonArray("saved")?.forEach { keys.add("$AIR_SONG:${it.asString}") }
        }
        return kinds to keys
    }

    private fun iso(at: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(at))
}
