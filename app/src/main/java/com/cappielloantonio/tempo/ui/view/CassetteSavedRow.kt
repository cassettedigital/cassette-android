package com.cappielloantonio.tempo.ui.view

import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.dialog.PlaylistChooserDialog
import com.cappielloantonio.tempo.util.Cassette
import com.cappielloantonio.tempo.util.CassetteRadio
import com.cappielloantonio.tempo.util.CassetteSaves
import com.cappielloantonio.tempo.util.CassetteSaves.Item
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.SearchViewModel
import com.google.android.material.snackbar.Snackbar
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors

/**
 * cassette round Save, part 2 (the founder's pick B, "by what's next"; the iPhone's SavedItemView): one save, drawn
 * as a row on the Saved page or as a tile on Home's Saved shelf, from the same ids in item_saved_row and
 * item_saved_tile. The row carries its one key at its end, the one the cloud names: Add to playlist, Buy, Look for
 * it, or the chevron.
 */
object CassetteSavedRow {
    enum class Form { ROW, TILE }

    private val lookups = Executors.newSingleThreadExecutor()

    @JvmStatic
    fun bind(root: View, item: Item, form: Form, actions: CassetteSavedActions) {
        val context = root.context
        val title = root.findViewById<TextView>(R.id.saved_title)
        val artist = root.findViewById<TextView>(R.id.saved_artist)
        val badge: TextView? = root.findViewById(R.id.saved_new)
        val cover = root.findViewById<ImageView>(R.id.saved_cover)
        val placeholder = root.findViewById<ImageView>(R.id.saved_placeholder)
        val mark = root.findViewById<ImageView>(R.id.saved_mark)
        val sourceLine: View? = root.findViewById(R.id.saved_source_line)
        val source: TextView? = root.findViewById(R.id.saved_source)

        title.text = item.title.orEmpty()
        val fresh = item.fresh?.title?.takeIf { item.kind == CassetteSaves.ARTIST }
        artist.text = when {
            fresh != null && form == Form.ROW -> fresh
            form == Form.TILE -> if (item.kind == CassetteSaves.ARTIST) "" else item.artist.orEmpty()
            else -> CassetteSaves.artistLine(item).orEmpty()
        }
        artist.visibility = if (artist.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        // a radio song's "heard on" has no third line, so its artist line may take two at a phone's width
        artist.maxLines = if (form == Form.ROW && item.isAirSong) 2 else 1
        badge?.visibility = if (fresh != null && form == Form.ROW) View.VISIBLE else View.GONE

        // where it came from: the row's third line, the tile's mark on its cover
        val line = CassetteSaves.sourceLine(item, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        source?.text = line.orEmpty()
        sourceLine?.visibility = if (line == null) View.GONE else View.VISIBLE
        val fromRadio = item.source?.kind == "radio"
        val station = item.source?.stationId?.takeIf { fromRadio }?.let { CassetteRadio.bySlug(context, it) }
        val markUrl = station?.imageUrl(96) ?: item.source?.mark?.takeIf { fromRadio }?.let { CassetteSavedActions.site(it) }
        mark.visibility = if (markUrl == null) View.GONE else View.VISIBLE
        if (markUrl != null) {
            round(mark, if (form == Form.TILE) 6f else 3f, false)
            Glide.with(mark).load(markUrl).into(mark)
        } else {
            Glide.with(mark).clear(mark)
        }

        // the cover: the cloud's picture; else for your own song or record, your library's; else a glyph
        val isArtist = item.kind == CassetteSaves.ARTIST
        round(cover, if (form == Form.TILE) 10f else 6f, isArtist)
        placeholder.setImageResource(if (item.isAirSong) R.drawable.ic_lucide_radio else R.drawable.ic_lucide_music)
        placeholder.visibility = View.VISIBLE
        cover.tag = item.id
        val url = item.imageUrl(if (form == Form.TILE) 344 else 96)
        if (url != null) {
            placeholder.visibility = View.GONE
            Glide.with(cover).load(url).into(cover)
        } else {
            Glide.with(cover).clear(cover)
            cover.setImageDrawable(null)
            if (item.owned) lookups.execute {
                val coverArt = CassetteSavedActions.ownedSongs(item).firstOrNull()?.coverArtId ?: return@execute
                cover.post {
                    if (cover.tag != item.id) return@post
                    placeholder.visibility = View.GONE
                    CustomGlideRequest.Builder.from(context, coverArt, CustomGlideRequest.ResourceType.Song).build().into(cover)
                }
            }
        }

        if (form == Form.ROW) paintKey(root, item, actions)

        root.setOnClickListener { actions.tap(item) }
        root.setOnLongClickListener { actions.menu(it, item); true }
        root.contentDescription = listOfNotNull(item.title, artist.text?.toString()?.takeIf { it.isNotEmpty() }, line)
            .joinToString(", ")
        // the swipe and the long-press, for TalkBack: Remove from Saved as the row's own action
        ViewCompat.replaceAccessibilityAction(
            root, AccessibilityActionCompat(R.id.saved_action_remove, context.getString(R.string.cassette_remove_from_saved)), null,
        ) { _, _ -> actions.remove(item); true }
    }

    private fun paintKey(root: View, item: Item, actions: CassetteSavedActions) {
        val buy = root.findViewById<View>(R.id.saved_key_buy)
        val round = root.findViewById<ImageButton>(R.id.saved_key_round)
        val open = root.findViewById<View>(R.id.saved_key_open)
        buy.visibility = View.GONE
        round.visibility = View.GONE
        open.visibility = View.GONE
        when (item.next) {
            "buy" -> {
                buy.visibility = View.VISIBLE
                buy.setOnClickListener { actions.key(item) }
            }
            "add_to_playlist", "look_for_it" -> {
                val playlist = item.next == "add_to_playlist"
                round.visibility = View.VISIBLE
                round.setImageResource(if (playlist) R.drawable.ic_playlist_add else R.drawable.ic_lucide_search)
                round.contentDescription = root.context.getString(
                    if (playlist) R.string.cassette_saved_add_to_playlist else R.string.cassette_saved_look_for_it
                )
                round.setOnClickListener { actions.key(item) }
            }
            "open" -> open.visibility = View.VISIBLE
        }
    }

    private fun round(view: View, cornerDp: Float, circle: Boolean) {
        val r = cornerDp * view.resources.displayMetrics.density
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (circle) outline.setOval(0, 0, v.width, v.height) else outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        view.clipToOutline = true
        view.invalidateOutline()
    }
}

/**
 * What a save does when it's tapped, when its key is pressed, and its long-press menu: the same on Home's shelf and
 * on the Saved page. Settling (Add to playlist, Buy, Remove) takes the row out with the kit's toast and Undo.
 */
@UnstableApi
class CassetteSavedActions(
    private val fragment: Fragment,
    private val browser: () -> ListenableFuture<MediaBrowser>?,
) {
    private val context get() = fragment.requireContext()
    private val activity get() = fragment.requireActivity() as MainActivity

    companion object {
        private val work = Executors.newSingleThreadExecutor()

        /** The website's address for a page path; the cloud's base, so a test build's stand-in serves it too. */
        @JvmStatic
        fun site(path: String?): String? = path?.let { if (it.startsWith("http")) it else Cassette.BASE_URL + it }

        /** Your own copy of a saved song, or a saved record's songs in play order, from what this phone holds. */
        @JvmStatic
        fun ownedSongs(item: Item): List<Download> {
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
    }

    /**
     * The row: your own song or record plays from this phone; a radio song we can't name is looked for here; the rest
     * open the read's `href` (a song you don't own lands on the song on its record's page, its preview one press away).
     */
    fun tap(item: Item) {
        when {
            item.owned && (item.kind == CassetteSaves.SONG || item.kind == CassetteSaves.RECORD) -> play(item)
            item.isAirSong -> lookFor(item)
            else -> open(item.rowPage)
        }
    }

    /** The row's one key. */
    fun key(item: Item) {
        when (item.next) {
            "add_to_playlist" -> addToPlaylist(item)
            "buy" -> {
                // Buy hands off to the browser, as everywhere; pressing counts (the contract's "bought")
                open(item.page)
                settle(item, "bought", context.getString(R.string.cassette_saved_left, item.title.orEmpty()))
            }
            "look_for_it" -> lookFor(item)
            "open" -> open(item.rowPage)
        }
    }

    /** The long-press: Share, Remove from Saved, Go to Album. */
    fun menu(anchor: View, item: Item) {
        val popup = PopupMenu(context, anchor)
        val share = site(item.page)
        if (share != null) popup.menu.add(0, 1, 0, R.string.cassette_saved_share)
        popup.menu.add(0, 2, 1, R.string.cassette_remove_from_saved)
        // as on the iPhone: when the record has a page, or the song is your own (your copy of its album)
        if (recordPage(item) != null || (item.kind == CassetteSaves.SONG && item.owned)) {
            popup.menu.add(0, 3, 2, R.string.cassette_saved_go_to_album)
        }
        popup.setOnMenuItemClickListener { m ->
            when (m.itemId) {
                1 -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, listOfNotNull(item.title, item.artist).joinToString(" · ") + "\n" + share)
                }, null))
                2 -> remove(item)
                3 -> goToRecord(item)
            }
            true
        }
        popup.show()
    }

    /** Remove from Saved and the swipe: the row leaves with Undo, as on the website (a swipe is easy to make by mistake). */
    fun remove(item: Item) = settle(item, "removed", context.getString(R.string.cassette_saved_removed))

    private fun settle(item: Item, reason: String, words: String) {
        val app = context.applicationContext
        val host = fragment
        CassetteSaves.settle(app, item, reason) { restore ->
            if (restore == null || !host.isAdded || host.view == null) return@settle
            val bar = Snackbar.make(host.requireView(), words, 6000)
                .setAction(R.string.cassette_saved_undo) { CassetteSaves.undo(app, restore) }
                .setActionTextColor(ContextCompat.getColor(app, R.color.cs_accent))
            anchor(bar)
            bar.show()
        }
    }

    /** Your own song or record plays from this phone; one that isn't here yet says so (review 1, P4: never a dead tap). */
    private fun play(item: Item) {
        work.execute {
            val songs: List<Child> = ownedSongs(item)
            fragment.activity?.runOnUiThread {
                val future = browser() ?: return@runOnUiThread
                // review 1, P4 (the navigator's call A): Android stays offline-first, so your own music that isn't on
                // this phone says so, and the row stays in Saved
                if (songs.isNotEmpty()) MediaManager.startQueue(future, songs, 0)
                else say(context.getString(R.string.cassette_saved_not_on_phone))
            }
        }
    }

    /** A line at the foot of the page, where the toast sits, with no Undo. */
    private fun say(words: String) {
        val host = fragment
        if (!host.isAdded || host.view == null) return
        val bar = Snackbar.make(host.requireView(), words, Snackbar.LENGTH_LONG)
        anchor(bar)
        bar.show()
    }

    private fun anchor(bar: Snackbar) {
        val main = fragment.activity as? MainActivity
        val sheet = main?.bind?.playerBottomSheet
        val nav = main?.bind?.bottomNavigation
        when {
            sheet != null && sheet.visibility == View.VISIBLE -> bar.setAnchorView(sheet)
            nav != null && nav.visibility == View.VISIBLE -> bar.setAnchorView(nav)
        }
    }

    /**
     * Add to playlist: by the song's Cassette ids from the read, so it goes in whether this phone holds the song or
     * not; the phone's own copy only when the read gives no id. The row settles once the song is in, Create included.
     */
    private fun addToPlaylist(item: Item) {
        val localId = item.localId
        if (localId != null) {
            choose(item, Child(localId), localId, item.mbid)
            return
        }
        work.execute {
            val song = ownedSongs(item).firstOrNull()
            fragment.activity?.runOnUiThread {
                if (song != null) choose(item, Child(song.id), null, null)
                else say(context.getString(R.string.cassette_saved_not_on_phone))
            }
        }
    }

    private fun choose(item: Item, song: Child, localId: String?, mbid: String?) {
        if (!fragment.isAdded) return
        val dialog = PlaylistChooserDialog()
        dialog.arguments = android.os.Bundle().apply { putParcelable(Constants.TRACK_OBJECT, song) }
        dialog.savedLocalId = localId
        dialog.savedMbid = mbid
        dialog.onAdded = PlaylistChooserDialog.OnAdded { name ->
            settle(item, "playlist", context.getString(R.string.cassette_saved_added_to, name.orEmpty()))
        }
        dialog.show(activity.supportFragmentManager, null)
    }

    private fun lookFor(item: Item) {
        val words = listOfNotNull(item.artist, item.title).joinToString(" ")
        ViewModelProvider(activity)[SearchViewModel::class.java].query = words
        activity.navController.navigate(R.id.searchFragment)
    }

    private fun recordPage(item: Item): String? = when (item.kind) {
        CassetteSaves.RECORD -> item.page
        CassetteSaves.SONG -> item.record?.slug?.let { "/album/$it" }
        else -> null
    }

    /** Your own copy of the record when you have it, else its page on Cassette. */
    private fun goToRecord(item: Item) {
        val title = if (item.kind == CassetteSaves.RECORD) item.title else item.record?.title
        work.execute {
            val own = if (item.owned || item.kind == CassetteSaves.RECORD) CassetteRadio.onPhone(title, item.artist) else null
            fragment.activity?.runOnUiThread {
                if (own != null) {
                    activity.navController.navigate(R.id.albumPageFragment, android.os.Bundle().apply {
                        putParcelable(Constants.ALBUM_OBJECT, own)
                    })
                } else if (recordPage(item) != null) open(recordPage(item))
                else say(context.getString(R.string.cassette_saved_not_on_phone))
            }
        }
    }

    private fun open(page: String?) {
        val url = site(page) ?: return
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
}

/**
 * Saved's lists: the page (its title, then each pile's name and its rows) or Home's shelf (the newest tiles). Both
 * draw each save with [CassetteSavedRow].
 */
@UnstableApi
class CassetteSavedAdapter(
    private val actions: CassetteSavedActions,
    private val form: CassetteSavedRow.Form,
) : RecyclerView.Adapter<CassetteSavedAdapter.Holder>() {
    sealed class Entry {
        object Title : Entry()
        data class PileHead(val title: String, val count: Int) : Entry()
        data class Save(val item: Item) : Entry()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view)

    var entries: List<Entry> = emptyList()
        private set

    /** The page: its title, then the piles as the cloud sorts and names them. */
    fun setRead(read: CassetteSaves.Read) {
        entries = listOf(Entry.Title) + read.piles.orEmpty().filter { !it.saves.isNullOrEmpty() }.flatMap { pile ->
            listOf<Entry>(Entry.PileHead(pile.title, pile.saves.orEmpty().size)) + pile.saves.orEmpty().map { Entry.Save(it) }
        }
        @Suppress("NotifyDataSetChanged") notifyDataSetChanged()
    }

    /** The shelf: these saves as tiles. */
    fun setItems(items: List<Item>) {
        entries = items.map { Entry.Save(it) }
        @Suppress("NotifyDataSetChanged") notifyDataSetChanged()
    }

    override fun getItemCount() = entries.size

    override fun getItemViewType(position: Int) = when (entries[position]) {
        is Entry.Title -> 0
        is Entry.PileHead -> 1
        is Entry.Save -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return Holder(
            when (viewType) {
                0 -> inflater.inflate(R.layout.item_saved_title, parent, false)
                1 -> inflater.inflate(R.layout.item_saved_pile, parent, false)
                else -> inflater.inflate(
                    if (form == CassetteSavedRow.Form.TILE) R.layout.item_saved_tile else R.layout.item_saved_row, parent, false,
                )
            }
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        when (val e = entries[position]) {
            is Entry.Title -> Unit
            is Entry.PileHead -> {
                holder.itemView.findViewById<TextView>(R.id.saved_pile_title).text = e.title
                holder.itemView.findViewById<TextView>(R.id.saved_pile_count).text = e.count.toString()
            }
            is Entry.Save -> CassetteSavedRow.bind(holder.itemView, e.item, form, actions)
        }
    }

    /** The save at [position], for the swipe; null on a title or a pile's name. */
    fun itemAt(position: Int): Item? = (entries.getOrNull(position) as? Entry.Save)?.item
}
