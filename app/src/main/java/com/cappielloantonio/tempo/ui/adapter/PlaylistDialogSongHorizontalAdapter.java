package com.cappielloantonio.tempo.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.databinding.ItemTrackRowBinding;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.ui.view.CassetteTrackRow;

import java.util.Collections;
import java.util.List;

/**
 * The playlist editor's songs. cassette: on the one song row part (round 7a), with Android's drag mark: the editor
 * reorders them by a long-press and takes one out by a swipe (PlaylistEditorDialog's ItemTouchHelper).
 */
public class PlaylistDialogSongHorizontalAdapter extends RecyclerView.Adapter<PlaylistDialogSongHorizontalAdapter.ViewHolder> {
    private List<Child> songs;

    public PlaylistDialogSongHorizontalAdapter() {
        this.songs = Collections.emptyList();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemTrackRowBinding view = ItemTrackRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {
        Child song = songs.get(position);
        CassetteTrackRow.Row row = new CassetteTrackRow.Row();
        row.title = song.getTitle();
        row.line = song.getArtist();
        row.coverArtId = song.getCoverArtId();
        // no length here: the editor's rows end on the drag mark alone (round 7a review)
        row.reorders = true;
        CassetteTrackRow.bind(holder.item, row);
    }

    @Override
    public int getItemCount() {
        return songs.size();
    }

    public List<Child> getItems() {
        return this.songs;
    }

    public void setItems(List<Child> songs) {
        this.songs = songs;
        notifyDataSetChanged();
    }

    public Child getItem(int id) {
        return songs.get(id);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ItemTrackRowBinding item;

        ViewHolder(ItemTrackRowBinding item) {
            super(item.getRoot());

            this.item = item;
        }
    }
}
