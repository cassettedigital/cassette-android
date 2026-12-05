package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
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
import com.cappielloantonio.tempo.databinding.FragmentSavedBinding
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.view.CassetteSavedActions
import com.cappielloantonio.tempo.ui.view.CassetteSavedAdapter
import com.cappielloantonio.tempo.ui.view.CassetteSavedRow
import com.cappielloantonio.tempo.util.CassetteSaves
import com.google.common.util.concurrent.ListenableFuture

/**
 * cassette round Save, part 2 (the founder's pick B, "by what's next"; the iPhone's SavedVC): the piles as the cloud
 * sorts and names them, newest first inside each, a pile only when it isn't empty; each row's one key; the long-press
 * holds Share, Remove from Saved and Go to Album, and a swipe removes. Nothing saved: the kit's empty state.
 */
@UnstableApi
class SavedFragment : Fragment() {
    private var bind: FragmentSavedBinding? = null
    private var browser: ListenableFuture<MediaBrowser>? = null
    private lateinit var adapter: CassetteSavedAdapter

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
        // the page's own title is in its list; the bar never shows the app's name (it did after a recreate)
        activity.supportActionBar?.setDisplayShowTitleEnabled(false)
        b.toolbar.title = ""
        b.toolbar.setNavigationOnClickListener { activity.navController.navigateUp() }

        adapter = CassetteSavedAdapter(CassetteSavedActions(this) { browser }, CassetteSavedRow.Form.ROW)
        b.savedList.layoutManager = LinearLayoutManager(requireContext())
        b.savedList.adapter = adapter

        // a swipe removes (with Undo); a title or a pile's name doesn't move
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
                if (adapter.itemAt(vh.bindingAdapterPosition) == null) 0 else super.getSwipeDirs(rv, vh)

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val item = adapter.itemAt(vh.bindingAdapterPosition) ?: return
                CassetteSavedActions(this@SavedFragment) { browser }.remove(item)
            }
        }).attachToRecyclerView(b.savedList)

        CassetteSaves.saved(requireContext()).observe(viewLifecycleOwner) { read -> paint(read) }
    }

    private fun paint(read: CassetteSaves.Read) {
        val b = bind ?: return
        adapter.setRead(read)
        b.savedEmpty.visibility = if (read.isEmpty) View.VISIBLE else View.GONE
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
