package com.cappielloantonio.tempo.ui.adapter;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.Filterable;

import androidx.annotation.NonNull;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.ItemTrackRowBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.ui.view.CassetteTrackRow;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.subsonic.models.DiscTitle;
import com.cappielloantonio.tempo.util.CassetteOnPhone;
import com.cappielloantonio.tempo.util.CassetteRows;
import com.cappielloantonio.tempo.util.CassetteTrackSubtitle;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.MusicUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@UnstableApi
public class SongHorizontalAdapter extends RecyclerView.Adapter<SongHorizontalAdapter.ViewHolder> implements Filterable {
    private final ClickCallback click;
    private final boolean showCoverArt;
    private final boolean showAlbum;
    private final AlbumID3 album;
    /** When set (album/artist page), suppress a redundant primary and keep feat. guests. */
    private String contextArtist;

    private List<Child> songsFull;
    private List<Child> songs;
    private String currentFilter;

    // cassette: which row is sounding, and whether it is moving (paused rows
    // keep the marker but freeze the bars).
    private String nowPlayingId;
    private boolean nowPlayingIsPlaying;

    // cassette: the record's colour (CoverTint.text) for track numbers and the
    // playing bars on a record page; 0 = the quiet ink. The playing title stays
    // ink: the bars carry "this one" (iPhone e0b0efab).
    private int tint = 0;

    // cassette: MOST PLAYED rows (iPhone 0c326f66): the rank in the record's
    // colour beside a smaller 44dp cover, the album under the title.
    private boolean rankMode = false;

    public void setRankMode(boolean rankMode) {
        this.rankMode = rankMode;
        notifyDataSetChanged();
    }

    public void setTint(int color) {
        if (this.tint == color) return;
        this.tint = color;
        notifyDataSetChanged();
    }

    private final Filter filtering = new Filter() {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {
            List<Child> filteredList = new ArrayList<>();

            if (constraint == null || constraint.length() == 0) {
                filteredList.addAll(songsFull);
            } else {
                String filterPattern = constraint.toString().toLowerCase().trim();
                currentFilter = filterPattern;

                for (Child item : songsFull) {
                    if (item.getTitle().toLowerCase().contains(filterPattern)) {
                        filteredList.add(item);
                    }
                }
            }

            FilterResults results = new FilterResults();
            results.values = filteredList;

            return results;
        }

        @Override
        protected void publishResults(CharSequence constraint, FilterResults results) {
            songs = (List<Child>) results.values;
            notifyDataSetChanged();
        }
    };

    /**
     * cassette: the page's artist, again: an album page gets the record twice (what was
     * tapped, then the library's copy), and rows built on the first must follow the second.
     */
    public void setContextArtist(String artist) {
        if (java.util.Objects.equals(artist, contextArtist)) return;
        contextArtist = artist;
        notifyDataSetChanged();
    }

    public SongHorizontalAdapter(ClickCallback click, boolean showCoverArt, boolean showAlbum, AlbumID3 album) {
        this(click, showCoverArt, showAlbum, album, album != null ? album.getArtist() : null);
    }

    public SongHorizontalAdapter(
            ClickCallback click,
            boolean showCoverArt,
            boolean showAlbum,
            AlbumID3 album,
            String contextArtist
    ) {
        this.click = click;
        this.showCoverArt = showCoverArt;
        this.showAlbum = showAlbum;
        this.songs = Collections.emptyList();
        this.songsFull = Collections.emptyList();
        this.currentFilter = "";
        this.album = album;
        this.contextArtist = contextArtist;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemTrackRowBinding view = ItemTrackRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(view);
    }

    /** cassette: every song list draws on the one song row part (round 7a); this says what the row shows. */
    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {
        Child song = songs.get(position);
        CassetteTrackRow.Row row = new CassetteTrackRow.Row();
        row.lead = CassetteRows.lead(showCoverArt, rankMode);
        row.title = song.getTitle();

        // cassette: album/artist context: hide a redundant primary, keep "feat. X".
        // showAlbum lists (Search, MOST PLAYED) put the album name under the title.
        if (this.showAlbum) {
            row.line = song.getAlbum();
        } else if (this.contextArtist != null && !this.contextArtist.trim().isEmpty()) {
            row.line = CassetteTrackSubtitle.contextual(song.getArtist(), this.contextArtist);
        } else {
            row.line = song.getArtist();
        }

        row.number = rankMode ? String.valueOf(position + 1)
                : MusicUtil.getReadableTrackNumber(holder.itemView.getContext(), song.getTrack());
        row.coverArtId = song.getCoverArtId();
        row.durationSeconds = song.getDuration();
        row.tint = tint;
        // a record's page is one tight line a song (the iPhone's 52 rows); rows with a cover keep the kit's 76
        row.compact = !showCoverArt;
        row.playing = nowPlayingId != null && nowPlayingId.equals(song.getId());
        row.moving = row.playing && nowPlayingIsPlaying;
        row.playable = CassetteOnPhone.playable(song);
        row.group = discLabel(holder, position);

        CassetteTrackRow.bind(holder.item, row);
    }

    /**
     * cassette: an album's disc label (GroupLabel), over the first song of each disc of a record that really spans
     * discs ("DISC 2", or "DISC 2 · its title"); null on every other row, so a recycled row never carries one down.
     */
    private String discLabel(ViewHolder holder, int position) {
        List<Integer> discs = new ArrayList<>();
        for (Child s : songs) discs.add(s != null ? s.getDiscNumber() : null);
        if (!CassetteRows.opensDisc(discs, position, !showCoverArt)) return null;
        Integer disc = songs.get(position).getDiscNumber();
        if (disc == null) return null;
        String label = holder.itemView.getContext().getString(R.string.disc_titleless, disc.toString());
        if (album != null && album.getDiscTitles() != null) {
            Optional<DiscTitle> discTitle = album.getDiscTitles().stream().filter(title -> Objects.equals(title.getDisc(), disc)).findFirst();
            if (discTitle.isPresent() && discTitle.get().getTitle() != null && !discTitle.get().getTitle().isEmpty()) {
                label = holder.itemView.getContext().getString(R.string.disc_titlefull, disc.toString(), discTitle.get().getTitle());
            }
        }
        return label;
    }

    @Override
    public int getItemCount() {
        return songs.size();
    }

    public void setItems(List<Child> songs) {
        this.songsFull = songs != null ? songs : Collections.emptyList();
        filtering.filter(currentFilter);
        notifyDataSetChanged();
    }

    /**
     * cassette: the id of the track currently sounding, pushed in by the host
     * fragment from the app-wide now-playing signal. Null clears the marker.
     */
    public void setNowPlaying(String mediaId, boolean isPlaying) {
        if (Objects.equals(this.nowPlayingId, mediaId) && this.nowPlayingIsPlaying == isPlaying) return;
        this.nowPlayingId = mediaId;
        this.nowPlayingIsPlaying = isPlaying;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return position;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public Filter getFilter() {
        return filtering;
    }

    public Child getItem(int id) {
        return songs.get(id);
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        ItemTrackRowBinding item;

        ViewHolder(ItemTrackRowBinding item) {
            super(item.getRoot());

            this.item = item;

            // the row's body takes the tap and the long-press (the song's menu), so its ripple is the row's, never the disc label's
            item.trackRowBody.setOnClickListener(v -> onClick());
            item.trackRowBody.setOnLongClickListener(v -> onLongClick());
        }

        public void onClick() {
            Bundle bundle = new Bundle();
            bundle.putParcelableArrayList(Constants.TRACKS_OBJECT, new ArrayList<>(MusicUtil.limitPlayableMedia(songs, getBindingAdapterPosition())));
            bundle.putInt(Constants.ITEM_POSITION, MusicUtil.getPlayableMediaPosition(songs, getBindingAdapterPosition()));

            click.onMediaClick(bundle);
        }

        private boolean onLongClick() {
            Bundle bundle = new Bundle();
            bundle.putParcelable(Constants.TRACK_OBJECT, songs.get(getBindingAdapterPosition()));

            click.onMediaLongClick(bundle);

            return true;
        }
    }

    public void sort(String order) {
        switch (order) {
            case Constants.MEDIA_BY_TITLE:
                songs.sort(Comparator.comparing(Child::getTitle));
                break;
            case Constants.MEDIA_MOST_RECENTLY_STARRED:
                songs.sort(Comparator.comparing(Child::getStarred, Comparator.nullsLast(Comparator.reverseOrder())));
                break;
            case Constants.MEDIA_LEAST_RECENTLY_STARRED:
                songs.sort(Comparator.comparing(Child::getStarred, Comparator.nullsLast(Comparator.naturalOrder())));
                break;
        }

        notifyDataSetChanged();
    }
}
