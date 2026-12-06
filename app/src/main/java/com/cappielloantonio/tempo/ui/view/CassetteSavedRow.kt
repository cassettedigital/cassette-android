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
import com.cappielloantonio.tempo.databinding.ItemPlaylistRowBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.repository.PlaylistRepository
import com.cappielloantonio.tempo.ui.dialog.PlaylistEditorDialog
import com.cappielloantonio.tempo.util.Cassette
import com.cappielloantonio.tempo.util.CassetteRadio
import com.cappielloantonio.tempo.util.CassetteSaves
import com.cappielloantonio.tempo.util.CassetteSavedSongs
import com.cappielloantonio.tempo.util.CassetteLocalId
import com.cappielloantonio.tempo.util.CassetteSaves.Item
import com.cappielloantonio.tempo.util.CassetteSyncApi
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.SearchViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.common.util.concurrent.ListenableFuture
import java.util.UUID
import java.util.concurrent.Executors

/**
 * cassette round Save (the founder's filters, 12-05; the iPhone's SavedItemView): one save, drawn as a row on the
 * Saved page or as a tile on Home's Saved shelf, from the same ids in item_saved_row and item_saved_tile. The row
 * carries the keys its facts allow (kind and owned, the contract's table), never a guessed intent.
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
        // whole names at a phone's width: the artist line may take two lines in a row, rather than be cut beside keys
        artist.maxLines = if (form == Form.ROW) 2 else 1
        badge?.visibility = if (fresh != null && form == Form.ROW) View.VISIBLE else View.GONE

        // where it came from: the row's third line, the tile's mark on its cover
        val parts = CassetteSaves.sourceParts(item, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        val line = parts?.let { (label, time) -> if (time == null) label else "$label, $time" }
        // the name may shorten; the time stays whole beside it
        source?.text = parts?.let { (label, time) -> if (time == null) label else "$label," }.orEmpty()
        val sourceTime: TextView? = root.findViewById(R.id.saved_source_time)
        sourceTime?.text = parts?.second.orEmpty()
        sourceTime?.visibility = if (parts?.second == null) View.GONE else View.VISIBLE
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

    /** The keys this save's facts allow (the contract's "A row's buttons, by fact"), as many as fit beside a whole name. */
    private fun paintKey(root: View, item: Item, actions: CassetteSavedActions) {
        val preview = root.findViewById<View>(R.id.saved_key_preview)
        val buy = root.findViewById<View>(R.id.saved_key_buy)
        val round = root.findViewById<ImageButton>(R.id.saved_key_round)
        val open = root.findViewById<View>(R.id.saved_key_open)
        listOf(preview, buy, round, open).forEach { it.visibility = View.GONE }
        when {
            item.kind == CassetteSaves.ARTIST -> open.visibility = View.VISIBLE
            item.isAirSong -> {
                round.visibility = View.VISIBLE
                round.setImageResource(R.drawable.ic_lucide_search)
                round.contentDescription = root.context.getString(R.string.cassette_saved_look_for_it)
                round.setOnClickListener { actions.lookFor(item) }
            }
            CassetteSaves.isYours(item) && item.kind == CassetteSaves.SONG -> {
                round.visibility = View.VISIBLE
                round.setImageResource(R.drawable.ic_playlist_add)
                round.contentDescription = root.context.getString(R.string.cassette_saved_add_to_playlist)
                round.setOnClickListener { actions.addToPlaylist(item) }
            }
            CassetteSaves.isYours(item) -> Unit // your record: the tap plays it
            else -> {
                preview.visibility = View.VISIBLE
                preview.setOnClickListener { actions.preview(item) }
                buy.visibility = View.VISIBLE
                buy.setOnClickListener { actions.buy(item) }
            }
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
 * What a save does when it's tapped, when its keys are pressed, and its long-press menu: the same on Home's shelf and
 * on the Saved page. Nothing settles (the founder, 12-05): Add to playlist keeps the song and Buy hands off to the
 * browser; only Remove (the menu, a swipe) takes a save out, with Undo.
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
        fun ownedSongs(item: Item): List<Download> = CassetteSavedSongs.onPhone(item)

        /** Saved songs, your own, newest first, as this phone holds them (the saved-songs playlist). */
        @JvmStatic
        fun savedSongsOnPhone(read: CassetteSaves.Read): List<Download> = CassetteSavedSongs.onPhone(read)
    }

    /**
     * The row, by fact: your own song plays from there on in Saved songs; your own record plays; a song you don't own
     * previews (the read's `href`, the song on its record's page); a radio song is looked for here; a record you don't
     * own and an artist open their page.
     */
    fun tap(item: Item) {
        when {
            CassetteSaves.isYours(item) && item.kind == CassetteSaves.SONG -> playFrom(item)
            CassetteSaves.isYours(item) -> play(item)
            item.isAirSong -> lookFor(item)
            else -> open(item.rowPage)
        }
    }

    /** Preview: the read's `href`, where the website plays the preview (the phone has none of its own). */
    fun preview(item: Item) = open(item.rowPage)

    /** Buy hands off to the browser, as everywhere. The save stays: buying moves it to Yours once the fact changes. */
    fun buy(item: Item) = open(item.page ?: item.rowPage)

    /** Play and Shuffle at the top of Yours › Songs: exactly these songs, newest first, as this phone holds them. */
    fun playSaved(shuffle: Boolean) {
        val read = CassetteSaves.read(context)
        work.execute {
            val songs: List<Child> = savedSongsOnPhone(read)
            fragment.activity?.runOnUiThread {
                val future = browser() ?: return@runOnUiThread
                if (songs.isEmpty()) say(context.getString(R.string.cassette_saved_not_on_phone))
                else MediaManager.startQueue(future, if (shuffle) songs.shuffled() else songs, 0)
            }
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

    /** Remove from Saved and the swipe: the only way a save leaves, with Undo (a swipe is easy to make by mistake). */
    fun remove(item: Item) {
        val app = context.applicationContext
        val host = fragment
        CassetteSaves.remove(app, item) { restore ->
            if (restore == null || !host.isAdded || host.view == null) return@remove
            val bar = Snackbar.make(host.requireView(), app.getString(R.string.cassette_saved_removed), 6000)
                .setAction(R.string.cassette_saved_undo) { CassetteSaves.undo(app, restore) }
                .setActionTextColor(ContextCompat.getColor(app, R.color.cs_accent))
            anchor(bar)
            bar.show()
        }
    }

    /** Your own song plays from there on in Saved songs; one that isn't on this phone says so (P4, A: offline-first). */
    private fun playFrom(item: Item) {
        val items = CassetteSaves.view(CassetteSaves.read(context), CassetteSaves.Whose.YOURS, CassetteSaves.What.SONGS)
        work.execute {
            val held = items.map { it to ownedSongs(it).firstOrNull() }
            val tapped = held.firstOrNull { it.first.id == item.id }?.second
            fragment.activity?.runOnUiThread {
                val future = browser() ?: return@runOnUiThread
                if (tapped == null) {
                    say(context.getString(R.string.cassette_saved_not_on_phone))
                } else {
                    val songs: List<Child> = held.mapNotNull { it.second }
                    MediaManager.startQueue(future, songs, songs.indexOf(tapped).coerceAtLeast(0))
                }
            }
        }
    }

    /** Your own record plays, and nothing else plays it; one that isn't on this phone says so. */
    private fun play(item: Item) {
        work.execute {
            val songs: List<Child> = ownedSongs(item)
            fragment.activity?.runOnUiThread {
                val future = browser() ?: return@runOnUiThread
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
     * Add to playlist, one or several (the founder, 12-05): the chooser ticks the playlists the song is already in; a
     * tick puts it in at once and an un-tick takes it out. By the song's Cassette ids from the read, so it works
     * whether this phone holds the song or not. The song stays in Saved.
     */
    fun addToPlaylist(item: Item) {
        work.execute {
            val held = if (item.localId == null) ownedSongs(item).firstOrNull() else null
            val localId = item.localId ?: held?.let {
                it.cassetteLocalId ?: CassetteLocalId.compute(it.artist.orEmpty(), it.title.orEmpty(), it.duration ?: 0)
            }
            val mbid = item.mbid ?: held?.mbid
            val bearer = Preferences.getCassetteBearerToken()
            val lists = if (localId == null || bearer == null) null else runCatching { CassetteSyncApi.listPlaylists(bearer, true) }.getOrNull()
            fragment.activity?.runOnUiThread {
                when {
                    localId == null -> say(context.getString(R.string.cassette_saved_not_on_phone))
                    lists == null -> say(context.getString(R.string.cassette_remove_offline))
                    else -> chooser(localId, mbid, lists)
                }
            }
        }
    }

    private fun chooser(localId: String, mbid: String?, lists: List<CassetteSyncApi.CloudPlaylist>) {
        if (!fragment.isAdded) return
        val repo = PlaylistRepository()
        // the playlist item that holds this song in each playlist, so an un-tick takes exactly that one out
        val itemIds: Array<String?> = lists.map { pl -> pl.items.firstOrNull { it.cassetteLocalId == localId }?.id }.toTypedArray()
        val checked = BooleanArray(lists.size) { itemIds[it] != null }
        val builder = MaterialAlertDialogBuilder(context).setTitle(R.string.cassette_saved_add_to_playlist)
        if (lists.isEmpty()) {
            builder.setMessage(R.string.cassette_saved_no_playlists)
        } else {
            // one playlist a row, on the playlist row part with Android's own tick (round 7a, the rows)
            val rows = PlaylistTicks(lists, checked)
            fun undoTick(which: Int, on: Boolean) {
                checked[which] = on
                rows.notifyItemChanged(which)
                say(context.getString(R.string.cassette_remove_offline))
            }
            rows.onTick = { which ->
                val on = !checked[which]
                checked[which] = on
                rows.notifyItemChanged(which)
                if (on) {
                    val itemId = UUID.randomUUID().toString()
                    itemIds[which] = itemId
                    repo.addSavedSongItem(lists[which].id, itemId, localId, mbid) { ok ->
                        if (!ok) { itemIds[which] = null; undoTick(which, false) }
                    }
                } else {
                    itemIds[which]?.let { itemId ->
                        itemIds[which] = null
                        repo.removePlaylistItem(lists[which].id, itemId) { ok ->
                            if (!ok) { itemIds[which] = itemId; undoTick(which, true) }
                        }
                    }
                }
            }
            builder.setView(RecyclerView(context).apply {
                layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context)
                adapter = rows
            })
        }
        builder.setNeutralButton(R.string.cassette_saved_new_playlist) { _, _ -> newPlaylist(localId, mbid) }
        builder.setPositiveButton(R.string.cassette_saved_done, null)
        builder.show()
    }

    /** The chooser's rows: each playlist on the playlist row part, ticked when the song is in it; a tap toggles it. */
    private class PlaylistTicks(
        private val lists: List<CassetteSyncApi.CloudPlaylist>,
        private val checked: BooleanArray,
    ) : RecyclerView.Adapter<PlaylistTicks.Holder>() {
        var onTick: (Int) -> Unit = {}

        class Holder(val bind: ItemPlaylistRowBinding) : RecyclerView.ViewHolder(bind.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val holder = Holder(ItemPlaylistRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            holder.bind.playlistRowTick.visibility = View.VISIBLE
            holder.itemView.setOnClickListener {
                val at = holder.bindingAdapterPosition
                if (at != RecyclerView.NO_POSITION) onTick(at)
            }
            // TalkBack hears a box to tick, as the system's own list said it
            ViewCompat.setAccessibilityDelegate(holder.itemView, object : androidx.core.view.AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    val at = holder.bindingAdapterPosition
                    info.isCheckable = true
                    info.isChecked = at != RecyclerView.NO_POSITION && checked[at]
                }
            })
            return holder
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val list = lists[position]
            val n = list.items.size
            holder.bind.playlistRowName.text = list.name
            holder.bind.playlistRowLine.text = holder.itemView.resources.getQuantityString(R.plurals.cassette_song_count, n, n)
            holder.bind.playlistRowTick.isChecked = checked[position]
            CustomGlideRequest.Builder.from(holder.itemView.context, PlaylistRepository.coverOf(list), CustomGlideRequest.ResourceType.Playlist)
                .build().into(holder.bind.playlistRowCover)
        }

        override fun getItemCount(): Int = lists.size
    }

    /** New playlist, from the chooser: the playlist made with the saved song in it (the song stays in Saved). */
    private fun newPlaylist(localId: String, mbid: String?) {
        if (!fragment.isAdded) return
        val editor = PlaylistEditorDialog(null)
        editor.arguments = android.os.Bundle().apply { putParcelable(Constants.TRACK_OBJECT, Child(localId)) }
        editor.savedLocalId = localId
        editor.savedMbid = mbid
        editor.show(activity.supportFragmentManager, null)
    }

    /** Look for it: Android's own search, with the artist and the title as the station gave them. */
    fun lookFor(item: Item) {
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
 * Saved's lists: one view of the page (Play and Shuffle on Yours › Songs, then the time headers and their rows) or
 * Home's shelf (the newest tiles). Both draw each save with [CassetteSavedRow].
 */
@UnstableApi
class CassetteSavedAdapter(
    private val actions: CassetteSavedActions,
    private val form: CassetteSavedRow.Form,
) : RecyclerView.Adapter<CassetteSavedAdapter.Holder>() {
    sealed class Entry {
        object Play : Entry()
        data class Head(val time: CassetteSaves.When) : Entry()
        data class Save(val item: Item) : Entry()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view)

    var entries: List<Entry> = emptyList()
        private set

    /** One view of the page: [items] newest first under their time headers; Play and Shuffle on top when [playable]. */
    fun setView(items: List<Item>, playable: Boolean) {
        val out = mutableListOf<Entry>()
        if (playable && items.isNotEmpty()) out += Entry.Play
        var last: CassetteSaves.When? = null
        for (item in items) {
            val time = CassetteSaves.whenOf(item)
            if (time != last) { out += Entry.Head(time); last = time }
            out += Entry.Save(item)
        }
        entries = out
        @Suppress("NotifyDataSetChanged") notifyDataSetChanged()
    }

    /** The shelf: these saves as tiles. */
    fun setItems(items: List<Item>) {
        entries = items.map { Entry.Save(it) }
        @Suppress("NotifyDataSetChanged") notifyDataSetChanged()
    }

    override fun getItemCount() = entries.size

    override fun getItemViewType(position: Int) = when (entries[position]) {
        is Entry.Play -> 0
        is Entry.Head -> 1
        is Entry.Save -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return Holder(
            when (viewType) {
                0 -> inflater.inflate(R.layout.item_saved_play, parent, false)
                1 -> inflater.inflate(R.layout.item_saved_head, parent, false)
                else -> inflater.inflate(
                    if (form == CassetteSavedRow.Form.TILE) R.layout.item_saved_tile else R.layout.item_saved_row, parent, false,
                )
            }
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        when (val e = entries[position]) {
            is Entry.Play -> {
                holder.itemView.findViewById<View>(R.id.saved_play).setOnClickListener { actions.playSaved(false) }
                holder.itemView.findViewById<View>(R.id.saved_shuffle).setOnClickListener { actions.playSaved(true) }
            }
            is Entry.Head -> {
                holder.itemView.findViewById<TextView>(R.id.saved_head_title).setText(
                    when (e.time) {
                        CassetteSaves.When.TODAY -> R.string.cassette_saved_today
                        CassetteSaves.When.THIS_WEEK -> R.string.cassette_saved_this_week
                        CassetteSaves.When.EARLIER -> R.string.cassette_saved_earlier
                    }
                )
                holder.itemView.findViewById<View>(R.id.saved_head_count).visibility = View.GONE
            }
            is Entry.Save -> CassetteSavedRow.bind(holder.itemView, e.item, form, actions)
        }
    }

    /** The save at [position], for the swipe; null on Play and Shuffle or a time header. */
    fun itemAt(position: Int): Item? = (entries.getOrNull(position) as? Entry.Save)?.item
}
