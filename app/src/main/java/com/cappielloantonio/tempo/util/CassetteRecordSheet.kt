package com.cappielloantonio.tempo.util

import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.cappielloantonio.tempo.R
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.RelativeCornerSize

/**
 * A record's actions sheet (sheet_record_actions, the kit's Menu on Android; PXL-09, PXL-V04, design wave 6
 * stop 5): what the album sheet and the artist sheet share, said once.
 */
object CassetteRecordSheet {
    /** Set by a record's own page: its keys already play the record, so the sheet doesn't repeat them. */
    const val ON_ITS_PAGE = "cassette_sheet_on_its_page"

    /** Set by an artist's page for one of their albums: Go to artist would go nowhere new. */
    const val ON_ARTIST_PAGE = "cassette_sheet_on_artist_page"

    /** The arguments for a sheet opened from its record's own page. */
    @JvmStatic
    fun onItsPage(args: Bundle): Bundle = args.apply { putBoolean(ON_ITS_PAGE, true) }

    /** The arguments for an album's sheet opened from its artist's page. */
    @JvmStatic
    fun onArtistPage(args: Bundle): Bundle = args.apply { putBoolean(ON_ARTIST_PAGE, true) }

    /**
     * The sheet's head: the record's name in the card title's capitals and its line, its picture ringed, a
     * circle for an artist (PXL-18: an artist is a circle everywhere). Returns the picture for the caller to load.
     */
    @JvmStatic
    fun head(sheet: View, name: String?, line: String?, artist: Boolean): ShapeableImageView {
        sheet.findViewById<TextView>(R.id.record_sheet_name).text = name.orEmpty()
        sheet.findViewById<TextView>(R.id.record_sheet_line).apply {
            text = line.orEmpty()
            visibility = if (line.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        val picture = sheet.findViewById<ShapeableImageView>(R.id.record_sheet_picture)
        if (artist) {
            picture.shapeAppearanceModel = picture.shapeAppearanceModel.toBuilder().setAllCornerSizes(RelativeCornerSize(0.5f)).build()
        }
        return picture
    }

    /** Play and Shuffle show only away from the record's own page. */
    @JvmStatic
    fun playRows(sheet: View, args: Bundle?) {
        val away = args?.getBoolean(ON_ITS_PAGE, false) != true
        for (id in intArrayOf(R.id.record_sheet_play, R.id.record_sheet_shuffle)) {
            sheet.findViewById<View>(id).visibility = if (away) View.VISIBLE else View.GONE
        }
    }
}
