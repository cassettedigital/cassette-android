package com.cappielloantonio.tempo.util

import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ViewRecordHeadBinding

/**
 * A record's head (view_record_head, the kit's Hero on Android; design wave 6 stop 5): what differs between the
 * pages that draw it, said once here.
 */
object CassetteRecordHead {
    /**
     * The line under the name holds a playlist's own words, not an artist: up to four lines in the smaller
     * answer, nothing to tap, and none at all until there are words.
     */
    @JvmStatic
    fun ownWords(head: ViewRecordHeadBinding) {
        head.recordLine.apply {
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.kit_type_answer_compact))
            background = null
            isClickable = false
            visibility = View.GONE
        }
    }
}
