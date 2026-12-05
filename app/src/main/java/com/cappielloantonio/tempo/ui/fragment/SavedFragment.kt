package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSavedBinding
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.view.CassetteSavedActions
import com.cappielloantonio.tempo.ui.view.CassetteSavedAdapter
import com.cappielloantonio.tempo.ui.view.CassetteSavedRow
import com.cappielloantonio.tempo.util.CassetteSaves
import com.cappielloantonio.tempo.util.CassetteSaves.What
import com.cappielloantonio.tempo.util.CassetteSaves.Whose
import com.google.common.util.concurrent.ListenableFuture

/**
 * cassette round Save (the founder's filters, 12-05; the iPhone's SavedVC): Saved as one list shown by fact, never
 * blended. Two switches: first Yours | Not yours, then Songs | Records, with Artists under Not yours only when one is
 * saved. It opens on the last view used; the first time, Yours › Songs if there's any, else Not yours. Inside a view,
 * newest first under time headers; Yours › Songs is the saved-songs playlist, with Play and Shuffle on top. Each row
 * carries the keys its facts allow; the long-press holds Share, Remove from Saved and Go to Album, and a swipe
 * removes, with Undo. Nothing else takes a save out. Opened from Playlists' "Saved songs" (the navigator's call A,
 * 12-05), it is held: a playlist where playlists live, titled "Saved songs", with Play and Shuffle and the rows, and no
 * switches; Saved with its switches is reached through its own doors.
 */
@UnstableApi
class SavedFragment : Fragment() {
    private var bind: FragmentSavedBinding? = null
    private var browser: ListenableFuture<MediaBrowser>? = null
    private lateinit var adapter: CassetteSavedAdapter
    private lateinit var actions: CassetteSavedActions
    private var whose: Whose? = null
    private var what: What? = null
    /** Held on Yours › Songs: opened as the "Saved songs" playlist. */
    private val held: Boolean get() = arguments?.getBoolean(ARG_SAVED_SONGS) == true
    /** While the switches are being set from the read, their listeners stay quiet. */
    private var painting = false

    companion object {
        private const val PREFS = "cassette_saved"
        private const val KEY_WHOSE = "whose"
        private const val KEY_WHAT = "what"

        /** Opens Saved held on Yours › Songs, as the "Saved songs" playlist (the pinned row in Playlists). */
        const val ARG_SAVED_SONGS = "cassette_saved_songs"
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSavedBinding.inflate(inflater, container, false)
        bind = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = bind ?: return
        val activity = requireActivity() as MainActivity
        activity.setSupportActionBar(b.toolbar)
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
        activity.supportActionBar?.setDisplayShowHomeEnabled(true)
        // the page's own title is under the bar; the bar never shows the app's name (it did after a recreate)
        activity.supportActionBar?.setDisplayShowTitleEnabled(false)
        b.toolbar.title = ""
        b.toolbar.setNavigationOnClickListener { activity.navController.navigateUp() }

        actions = CassetteSavedActions(this) { browser }
        adapter = CassetteSavedAdapter(actions, CassetteSavedRow.Form.ROW)
        b.savedList.layoutManager = LinearLayoutManager(requireContext())
        b.savedList.adapter = adapter

        // the last view used, kept on this device; the pinned "Saved songs" is held on Yours › Songs, no switches
        val prefs = requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (held) {
            whose = Whose.YOURS
            what = What.SONGS
            b.savedTitle.setText(R.string.cassette_saved_songs_playlist)
            b.savedEmptyWords.setText(R.string.cassette_saved_songs_empty)
            b.savedWhose.visibility = View.GONE
            b.savedWhat.visibility = View.GONE
        } else {
            whose = prefs.getString(KEY_WHOSE, null)?.let { runCatching { Whose.valueOf(it) }.getOrNull() }
            what = prefs.getString(KEY_WHAT, null)?.let { runCatching { What.valueOf(it) }.getOrNull() }
        }

        b.savedWhose.addOnButtonCheckedListener { _, id, checked ->
            if (!checked || painting) return@addOnButtonCheckedListener
            whose = if (id == R.id.saved_yours) Whose.YOURS else Whose.NOT_YOURS
            remember()
            paint(CassetteSaves.read(requireContext()))
        }
        b.savedWhat.addOnButtonCheckedListener { _, id, checked ->
            if (!checked || painting) return@addOnButtonCheckedListener
            what = when (id) {
                R.id.saved_records -> What.RECORDS
                R.id.saved_artists -> What.ARTISTS
                else -> What.SONGS
            }
            remember()
            paint(CassetteSaves.read(requireContext()))
        }

        // a swipe removes (with Undo); Play and Shuffle and the time headers don't move
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
                if (adapter.itemAt(vh.bindingAdapterPosition) == null) 0 else super.getSwipeDirs(rv, vh)

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val item = adapter.itemAt(vh.bindingAdapterPosition) ?: return
                actions.remove(item)
            }
        }).attachToRecyclerView(b.savedList)

        CassetteSaves.saved(requireContext()).observe(viewLifecycleOwner) { read -> paint(read) }
    }

    private fun remember() {
        val w = whose ?: return
        val t = what ?: return
        requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_WHOSE, w.name).putString(KEY_WHAT, t.name).apply()
    }

    private fun paint(read: CassetteSaves.Read) {
        val b = bind ?: return
        // held, it stays on Yours › Songs even with none (the opening rule would step to Not yours)
        val (w, t) = if (held) Whose.YOURS to What.SONGS else CassetteSaves.opening(read, whose, what)
        whose = w
        what = t
        painting = true
        val choices = CassetteSaves.choices(read, w)
        b.savedArtists.visibility = if (What.ARTISTS in choices) View.VISIBLE else View.GONE
        b.savedWhose.check(if (w == Whose.YOURS) R.id.saved_yours else R.id.saved_not_yours)
        b.savedWhat.check(
            when (t) {
                What.SONGS -> R.id.saved_songs
                What.RECORDS -> R.id.saved_records
                What.ARTISTS -> R.id.saved_artists
            }
        )
        painting = false
        val items = CassetteSaves.view(read, w, t)
        adapter.setView(items, playable = w == Whose.YOURS && t == What.SONGS)
        b.savedEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onStart() {
        super.onStart()
        val context = requireContext()
        browser = MediaBrowser.Builder(context, SessionToken(context, ComponentName(context, MediaService::class.java))).buildAsync()
        CassetteSaves.refresh(context, true)
    }

    override fun onStop() {
        browser?.let { MediaBrowser.releaseFuture(it) }
        browser = null
        super.onStop()
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }
}
