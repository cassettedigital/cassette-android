package com.cappielloantonio.tempo.ui.adapter;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.media3.session.MediaBrowser;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.ItemTrackRowBinding;
import com.cappielloantonio.tempo.ui.view.CassetteTrackRow;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.interfaces.MediaIndexCallback;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.MusicUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PlayerSongQueueAdapter extends RecyclerView.Adapter<PlayerSongQueueAdapter.ViewHolder> {
    private final ClickCallback click;

    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;
    private List<Child> songs;

    public PlayerSongQueueAdapter(ClickCallback click) {
        this.click = click;
        this.songs = Collections.emptyList();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemTrackRowBinding view = ItemTrackRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(view);
    }

    /**
     * cassette: Up Next's rows are the one song row part (round 7a): the cover, the title, the artist alone (no
     * length and quality clutter on the screen with the least room), the length, and Android's drag mark, since the
     * queue reorders by a long-press and drops a song by a swipe.
     */
    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {
        Child song = songs.get(position);
        CassetteTrackRow.Row row = new CassetteTrackRow.Row();
        row.title = song.getTitle();
        row.line = song.getArtist();
        row.coverArtId = song.getCoverArtId();
        row.durationSeconds = song.getDuration();
        row.reorders = true;
        CassetteTrackRow.bind(holder.item, row);

        MediaManager.getCurrentIndex(mediaBrowserListenableFuture, new MediaIndexCallback() {
            @Override
            public void onRecovery(int index) {
                // cassette: one list in play order with no history above it (iPhone
                // 518ef8b4). Played rows fold away (kept in the list so indexes stay
                // the player's); the song playing shows the waveform in its length's place,
                // in the record's colour.
                boolean played = position < index;
                ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
                int height = played ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (lp.height != height) {
                    lp.height = height;
                    holder.itemView.setLayoutParams(lp);
                }
                holder.itemView.setVisibility(played ? View.GONE : View.VISIBLE);

                row.playing = position == index;
                // the bars run on the song playing, as they did (the queue is redrawn on each song, not on a pause)
                row.moving = row.playing;
                CassetteTrackRow.bind(holder.item, row);
            }
        });
    }

    public List<Child> getItems() {
        return this.songs;
    }

    public void setItems(List<Child> songs) {
        this.songs = songs;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        if (songs == null) {
            return 0;
        }
        return songs.size();
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    public void setMediaBrowserListenableFuture(ListenableFuture<MediaBrowser> mediaBrowserListenableFuture) {
        this.mediaBrowserListenableFuture = mediaBrowserListenableFuture;
    }

    public Child getItem(int id) {
        return songs.get(id);
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        ItemTrackRowBinding item;

        ViewHolder(ItemTrackRowBinding item) {
            super(item.getRoot());

            this.item = item;

            item.trackRowBody.setOnClickListener(v -> onClick());
        }

        public void onClick() {
            Bundle bundle = new Bundle();
            bundle.putParcelableArrayList(Constants.TRACKS_OBJECT, new ArrayList<>(songs));
            bundle.putInt(Constants.ITEM_POSITION, getBindingAdapterPosition());

            click.onMediaClick(bundle);
        }
    }
}
