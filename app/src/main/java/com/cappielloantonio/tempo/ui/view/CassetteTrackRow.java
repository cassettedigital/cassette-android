package com.cappielloantonio.tempo.ui.view;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.bumptech.glide.Glide;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.ItemTrackRowBinding;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.util.CassetteRows;
import com.cappielloantonio.tempo.util.CoverTint;
import com.cappielloantonio.tempo.util.MusicUtil;

/**
 * cassette: the one binder of the song row part, item_track_row (round 7a, the rows). Every list of songs hands
 * it a {@link Row} and it draws: the lead (a cover, a track number, or a rank and a smaller cover), the title, one
 * line, the length or the waveform at the end, the dimming of a song this phone can't play, and the disc label
 * over a disc's first song. Hosts keep their own taps, long-presses, drags and swipes; they never touch the
 * part's views.
 */
public final class CassetteTrackRow {
    private CassetteTrackRow() {}

    /** One song as a row shows it. */
    public static final class Row {
        public CassetteRows.Lead lead = CassetteRows.Lead.ART;
        public String title;
        /** The one line under the title (the artist, or the album); null or blank hides it. */
        @Nullable public String line;
        /** The track number (NUMBER) or the rank (RANK). */
        @Nullable public String number;
        @Nullable public String coverArtId;
        @Nullable public Integer durationSeconds;
        /** This row is the song playing; [moving] while it sounds (the bars run). */
        public boolean playing;
        public boolean moving;
        /** The record's colour for the number and the bars on a record's page; 0 = the quiet ink and the playing record's colour. */
        public int tint;
        /** False dims the row: this phone can't play the song (CassetteOnPhone, the one rule every play path asks). */
        public boolean playable = true;
        /** A record's own tracklist: one line, the iPhone's 52 rows (AlbumDetailVC.rowHeight). */
        public boolean compact;
        /** A list that reorders by the row's long-press (Up Next, the playlist editor): Android's drag mark at the end. */
        public boolean reorders;
        /** The disc's label (GroupLabel) over this row, when it opens a disc. */
        @Nullable public String group;
    }

    public static void bind(ItemTrackRowBinding b, Row row) {
        Context c = b.getRoot().getContext();
        Resources res = c.getResources();

        // the disc's label, over its first song only
        boolean grouped = row.group != null && !row.group.isEmpty();
        b.trackRowGroup.getRoot().setVisibility(grouped ? View.VISIBLE : View.GONE);
        if (grouped) b.trackRowGroup.getRoot().setText(row.group);

        int height = res.getDimensionPixelSize(row.compact ? R.dimen.track_row_compact : R.dimen.kit_track_row_height);
        if (b.trackRowBody.getMinimumHeight() != height) b.trackRowBody.setMinimumHeight(height);

        bindLead(b, row, res);

        b.trackRowTitle.setText(row.title);
        boolean hasLine = row.line != null && !row.line.trim().isEmpty();
        b.trackRowLine.setVisibility(hasLine ? View.VISIBLE : View.GONE);
        b.trackRowLine.setText(hasLine ? row.line : "");

        CassetteRows.End end = CassetteRows.end(row.playing, row.durationSeconds, row.lead == CassetteRows.Lead.RANK);
        b.trackRowLength.setVisibility(end == CassetteRows.End.LENGTH ? View.VISIBLE : View.GONE);
        b.trackRowLength.setText(end == CassetteRows.End.LENGTH ? MusicUtil.getReadableDurationString(row.durationSeconds, false) : "");
        bindWaveform(b, row, c, end == CassetteRows.End.WAVEFORM);

        b.trackRowHandle.setVisibility(row.reorders ? View.VISIBLE : View.GONE);

        float alpha = row.playable ? 1f : ResourcesCompat.getFloat(res, R.dimen.kit_opacity_disabled);
        b.trackRowArt.setAlpha(alpha);
        b.trackRowNumber.setAlpha(alpha);
        b.trackRowWords.setAlpha(alpha);
        b.trackRowEnd.setAlpha(alpha);
    }

    private static void bindLead(ItemTrackRowBinding b, Row row, Resources res) {
        boolean art = row.lead != CassetteRows.Lead.NUMBER;
        boolean number = row.lead != CassetteRows.Lead.ART;
        b.trackRowNumber.setVisibility(number ? View.VISIBLE : View.GONE);
        b.trackRowArt.setVisibility(art ? View.VISIBLE : View.GONE);
        if (number) {
            b.trackRowNumber.setText(row.number != null ? row.number : "");
            b.trackRowNumber.setTextColor(row.tint != 0 ? row.tint : ContextCompat.getColor(b.getRoot().getContext(), R.color.cs_ink3));
        }

        // a cover is `lead` in from the side, the title `artGap` after it; a number sits at the side and the title
        // is `lead` past it; a rank's smaller cover (the iPhone's 44) sits a step past the rank, the title a step on
        int side = res.getDimensionPixelSize(R.dimen.kit_track_row_art);
        int artStart = res.getDimensionPixelSize(R.dimen.kit_track_row_lead);
        int wordsStart = res.getDimensionPixelSize(art ? R.dimen.kit_track_row_art_gap : R.dimen.kit_track_row_lead);
        if (row.lead == CassetteRows.Lead.RANK) {
            side = res.getDimensionPixelSize(R.dimen.track_row_rank_art);
            artStart = res.getDimensionPixelSize(R.dimen.kit_space_md);
            wordsStart = artStart;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.trackRowArt.getLayoutParams();
        if (lp.width != side || lp.height != side || lp.getMarginStart() != artStart) {
            lp.width = side;
            lp.height = side;
            lp.setMarginStart(artStart);
            b.trackRowArt.setLayoutParams(lp);
        }
        ViewGroup.MarginLayoutParams wp = (ViewGroup.MarginLayoutParams) b.trackRowWords.getLayoutParams();
        if (wp.getMarginStart() != wordsStart) {
            wp.setMarginStart(wordsStart);
            b.trackRowWords.setLayoutParams(wp);
        }

        if (art) {
            CustomGlideRequest.Builder
                    .from(b.getRoot().getContext(), row.coverArtId, CustomGlideRequest.ResourceType.Song)
                    .build()
                    .into(b.trackRowArt);
        } else {
            Glide.with(b.trackRowArt).clear(b.trackRowArt);
        }
    }

    /**
     * The waveform in the length's place on the song playing, in the record's colour (or the playing record's).
     * A recycled row keeps its AnimationDrawable running unless it's stopped, so every other row stops it.
     */
    private static void bindWaveform(ItemTrackRowBinding b, Row row, Context c, boolean show) {
        b.trackRowPlaying.setVisibility(show ? View.VISIBLE : View.GONE);
        Drawable bars = b.trackRowPlaying.getDrawable();
        if (show) {
            CoverTint playing = CoverTint.nowPlaying().getValue();
            b.trackRowPlaying.setColorFilter(row.tint != 0 ? row.tint : (playing != null ? playing : CoverTint.NEUTRAL).text(c));
        }
        if (bars instanceof AnimationDrawable) {
            if (show && row.moving) ((AnimationDrawable) bars).start();
            else ((AnimationDrawable) bars).stop();
        }
    }
}
