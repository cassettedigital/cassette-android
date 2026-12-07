package com.cappielloantonio.tempo.util

import android.content.Context
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Playlist

/**
 * cassette round Save (the founder, 12-05): Saved › Yours › Songs is the saved-songs playlist, the founder's
 * catch-all of every song you like, without records leaking in. It is pinned first in Playlists as "Saved songs" (and
 * first in Android Auto's playlists) once it holds [MIN_SONGS], the same list: your own saved songs, newest first. It
 * holds your own songs only, so the library rule holds.
 */
object CassetteSavedSongs {
    /** The pinned entry's id: never a cloud playlist's. */
    const val ID = "cassette-saved-songs"

    /**
     * "Saved songs" shows from this many songs (the founder, 12-07: "maybe a 'saved' playlist if you had enough"):
     * the bar a made-for-you playlist must clear to be shown, MIX_MIN_SONGS = 15 in
     * apps/cassette/src/lib/taste/made-for-you.ts:302. Below it, your saved songs play from Library › Saved › Yours ›
     * Songs. Playlists and Android Auto both ask [shows].
     */
    const val MIN_SONGS = 15

    /** Whether "Saved songs" shows for [count] songs. */
    @JvmStatic
    fun shows(count: Int): Boolean = count >= MIN_SONGS

    @JvmStatic
    fun isPinned(playlist: Playlist?): Boolean = playlist?.id == ID

    /** Your own saved songs, newest first. */
    @JvmStatic
    fun songs(context: Context): List<CassetteSaves.Item> =
        CassetteSaves.view(CassetteSaves.read(context), CassetteSaves.Whose.YOURS, CassetteSaves.What.SONGS)

    /** Your own copy of a saved song, or a saved record's songs in play order, from what this phone holds. Off the main thread. */
    @JvmStatic
    fun onPhone(item: CassetteSaves.Item): List<Download> {
        val dao = AppDatabase.getInstance().downloadDao()
        if (item.kind == CassetteSaves.RECORD) {
            val album: AlbumID3 = CassetteRadio.onPhone(item.title, item.artist) ?: return emptyList()
            return album.id?.let { dao.getAlbumSync(it) }.orEmpty()
        }
        val one = item.localId?.let { dao.getByCassetteLocalId(it) }
            ?: item.mbid?.let { dao.getByMbid(it) }
            ?: dao.getAllDownloadedSync().firstOrNull {
                CassetteSaves.norm(it.title) == CassetteSaves.norm(item.title) &&
                    CassetteSaves.norm(it.artist) == CassetteSaves.norm(item.artist)
            }
        return listOfNotNull(one)
    }

    /** Saved songs as this phone holds them, newest first (the saved-songs playlist; Android Auto too). Off the main thread. */
    @JvmStatic
    fun onPhone(read: CassetteSaves.Read): List<Download> =
        CassetteSaves.view(read, CassetteSaves.Whose.YOURS, CassetteSaves.What.SONGS).mapNotNull { onPhone(it).firstOrNull() }

    /** [playlists] with "Saved songs" pinned first, once you have [MIN_SONGS]. */
    @JvmStatic
    fun pinned(context: Context, playlists: List<Playlist>): List<Playlist> {
        val rest = playlists.filter { it.id != ID }
        val count = songs(context).size
        if (!shows(count)) return rest
        val saved = Playlist(ID).apply {
            name = context.getString(R.string.cassette_saved_songs_playlist)
            songCount = count
        }
        return listOf(saved) + rest
    }
}
