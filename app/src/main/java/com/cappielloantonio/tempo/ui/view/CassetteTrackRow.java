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
 * line, the length at the end, the playing song's waveform (in the number's place, or over the cover, as the
 * website's TrackRow), the dimming of a song this phone can't play, and the disc label over a disc's first song. Hosts keep their own taps, long-presses, drags and swipes; they never touch the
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
        /** A record's own tracklist: one line, the kit's short row (kit_track_row_short, the iPhone's 52). */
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

        int height = res.getDimensionPixelSize(row.compact ? R.dimen.kit_track_row_short : R.dimen.kit_track_row_height);
        if (b.trackRowBody.getMinimumHeight() != height) b.trackRowBody.setMinimumHeight(height);

        bindLead(b, row, res);

        b.trackRowTitle.setText(row.title);
        boolean hasLine = row.line != null && !row.line.trim().isEmpty();
        b.trackRowLine.setVisibility(hasLine ? View.VISIBLE : View.GONE);
        b.trackRowLine.setText(hasLine ? row.line : "");

        CassetteRows.End end = CassetteRows.end(row.durationSeconds, row.lead == CassetteRows.Lead.RANK);
        b.trackRowLength.setVisibility(end == CassetteRows.End.LENGTH ? View.VISIBLE : View.GONE);
        b.trackRowLength.setText(end == CassetteRows.End.LENGTH ? MusicUtil.getReadableDurationString(row.durationSeconds, false) : "");
        bindWaveform(b, row, c, CassetteRows.wave(row.lead, row.playing));

        b.trackRowHandle.setVisibility(row.reorders ? View.VISIBLE : View.GONE);

        float alpha = row.playable ? 1f : ResourcesCompat.getFloat(res, R.dimen.kit_opacity_disabled);
        b.trackRowArtBox.setAlpha(alpha);
        b.trackRowNumberBox.setAlpha(alpha);
        b.trackRowWords.setAlpha(alpha);
        b.trackRowLength.setAlpha(alpha);
    }

    private static void bindLead(ItemTrackRowBinding b, Row row, Resources res) {
        boolean art = row.lead != CassetteRows.Lead.NUMBER;
        boolean number = row.lead != CassetteRows.Lead.ART;
        b.trackRowNumberBox.setVisibility(number ? View.VISIBLE : View.GONE);
        b.trackRowArtBox.setVisibility(art ? View.VISIBLE : View.GONE);
        if (number) {
            b.trackRowNumber.setText(row.number != null ? row.number : "");
            b.trackRowNumber.setTextColor(row.tint != 0 ? row.tint : ContextCompat.getColor(b.getRoot().getContext(), R.color.cs_ink3));
        }

        // the leading slot (a cover or a number) starts at the row's gutter and the title sits `artGap` past it; MOST
        // PLAYED's rank stands first, its cover (the row's own 48, as the iPhone and the website draw it) a step past
        // it, the title a step on (the website's counted row, 12 between)
        int side = res.getDimensionPixelSize(R.dimen.kit_track_row_art);
        int artStart = 0;
        int wordsStart = res.getDimensionPixelSize(R.dimen.kit_track_row_art_gap);
        if (row.lead == CassetteRows.Lead.RANK) {
            artStart = res.getDimensionPixelSize(R.dimen.kit_space_md);
            wordsStart = artStart;
        }
        for (View cover : new View[]{b.trackRowArt, b.trackRowArtScrim}) {
            ViewGroup.LayoutParams lp = cover.getLayoutParams();
            if (lp.width != side || lp.height != side) {
                lp.width = side;
                lp.height = side;
                cover.setLayoutParams(lp);
            }
        }
        ViewGroup.MarginLayoutParams bp = (ViewGroup.MarginLayoutParams) b.trackRowArtBox.getLayoutParams();
        if (bp.getMarginStart() != artStart) {
            bp.setMarginStart(artStart);
            b.trackRowArtBox.setLayoutParams(bp);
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
     * The playing song's waveform, where the website's TrackRow puts it: in the number's place (the number hidden) on a
     * row with a number, else centred over the cover on the sunken paper's scrim. In the record's colour, or the
     * playing record's. A recycled row keeps its AnimationDrawable running unless it's stopped, so every other row
     * stops both.
     */
    private static void bindWaveform(ItemTrackRowBinding b, Row row, Context c, CassetteRows.Wave wave) {
        boolean onNumber = wave == CassetteRows.Wave.NUMBER;
        boolean onArt = wave == CassetteRows.Wave.ART;
        b.trackRowNumber.setVisibility(onNumber ? View.INVISIBLE : View.VISIBLE);
        b.trackRowNumberPlaying.setVisibility(onNumber ? View.VISIBLE : View.GONE);
        b.trackRowArtScrim.setVisibility(onArt ? View.VISIBLE : View.GONE);
        b.trackRowArtPlaying.setVisibility(onArt ? View.VISIBLE : View.GONE);
        // the playing song's title takes the waveform's colour, as the website's playing row does; every other title is ink
        int title = ContextCompat.getColor(c, R.color.cs_ink);
        if (wave != CassetteRows.Wave.NONE) {
            CoverTint playing = CoverTint.nowPlaying().getValue();
            int colour = row.tint != 0 ? row.tint : (playing != null ? playing : CoverTint.NEUTRAL).text(c);
            b.trackRowNumberPlaying.setColorFilter(colour);
            b.trackRowArtPlaying.setColorFilter(colour);
            title = colour;
        }
        b.trackRowTitle.setTextColor(title);
        run(b.trackRowNumberPlaying.getDrawable(), onNumber && row.moving);
        run(b.trackRowArtPlaying.getDrawable(), onArt && row.moving);
    }

    private static void run(Drawable bars, boolean on) {
        if (!(bars instanceof AnimationDrawable)) return;
        if (on) ((AnimationDrawable) bars).start();
        else ((AnimationDrawable) bars).stop();
    }
}
