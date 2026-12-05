package com.cappielloantonio.tempo.ui.view

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.ImageView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.CassetteSaves

/**
 * cassette round Save (the founder, 2026-12-05; the iPhone's SaveKey): the bookmark is Save's one glyph, outline when
 * not saved, filled once saved, and it answers with motion, not words: the fill springs on the kit's spring and the
 * phone taps once. No toast, no line.
 */
object CassetteSaveKey {
    /** The kit's spring (tokens.json motion.springCurve), over kit_motion_spring. */
    private val SPRING = PathInterpolator(0.34f, 1.45f, 0.64f, 1f)

    @JvmStatic
    fun glyph(saved: Boolean): Int = if (saved) R.drawable.ic_cs_bookmark_filled else R.drawable.ic_cs_bookmark

    /** What a menu row or a key says: what pressing it does (the same rule as Resume). */
    @JvmStatic
    fun words(view: View, saved: Boolean): String =
        view.context.getString(if (saved) R.string.cassette_remove_from_saved else R.string.cassette_save)

    /** A glyph-only key's picture and what TalkBack reads. */
    @JvmStatic
    fun paint(key: ImageView, saved: Boolean) {
        key.setImageResource(glyph(saved))
        key.contentDescription = key.context.getString(
            if (saved) R.string.cassette_saved_remove else R.string.cassette_save
        )
    }

    /**
     * The act's answer on [view] (the key's glyph): up from 70%, past full and back, on the kit's spring, and one
     * light tap. With animations off it simply changes.
     */
    @JvmStatic
    fun answer(view: View?) {
        if (view == null) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
        )
        val scale = Settings.Global.getFloat(view.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        if (scale == 0f || !view.isAttachedToWindow) return
        view.animate().cancel()
        view.scaleX = 0.7f
        view.scaleY = 0.7f
        view.animate().scaleX(1f).scaleY(1f)
            .setDuration(view.resources.getInteger(R.integer.kit_motion_spring).toLong())
            .setInterpolator(SPRING)
            .start()
    }

    /**
     * A page head's bookmark (the album and artist pages' toolbar, beside the ⋮): the glyph in the head's ink, and
     * the words TalkBack reads, which say what pressing does.
     */
    @JvmStatic
    fun paint(item: android.view.MenuItem?, context: android.content.Context, saved: Boolean, ink: Int) {
        if (item == null) return
        val icon = androidx.core.content.ContextCompat.getDrawable(context, glyph(saved))?.mutate()
        icon?.setTint(ink)
        item.icon = icon
        item.title = context.getString(if (saved) R.string.cassette_remove_from_saved else R.string.cassette_save)
        // a head key in its glass circle draws the item on its own view
        keyOf(item)?.let {
            it.setImageDrawable(icon)
            it.contentDescription = item.title
            androidx.appcompat.widget.TooltipCompat.setTooltipText(it, item.title)
        }
    }

    /** A head key's press, its menu item's own. */
    fun interface Press {
        fun press(item: android.view.MenuItem)
    }

    /**
     * A record or artist head's key in its glass circle (review 1, P1): the menu item's own action view takes its
     * glyph in [ink], its words for TalkBack and a long-press hint, and its press. The view takes the item's id, so
     * the bookmark's answer plays on it.
     */
    @JvmStatic
    fun glass(item: android.view.MenuItem?, ink: Int, press: Press) {
        if (item == null) return
        val key = keyOf(item) ?: return
        key.id = item.itemId
        key.setImageDrawable(item.icon?.mutate()?.also { it.setTint(ink) })
        key.contentDescription = item.title
        androidx.appcompat.widget.TooltipCompat.setTooltipText(key, item.title)
        key.setOnClickListener { press.press(item) }
    }

    /** A head key's own glyph view inside its glass frame, when the item draws one. */
    private fun keyOf(item: android.view.MenuItem?): ImageView? =
        item?.actionView?.findViewById(R.id.head_glass_key) ?: item?.actionView as? ImageView

    /** Saves or takes away [save] from a toolbar's bookmark ([id] in [root]) and answers on its view. */
    @JvmStatic
    fun toggle(root: View?, id: Int, save: CassetteSaves.Save) {
        val view = root?.findViewById<View>(id)
        if (view != null) toggle(view, save) else root?.let { CassetteSaves.toggle(it.context, save, null) }
    }

    /** Saves or takes away [save] and answers on [view]. Returns what it is now. */
    @JvmStatic
    fun toggle(view: View, save: CassetteSaves.Save): Boolean {
        val now = CassetteSaves.toggle(view.context, save, null)
        answer(view)
        return now
    }
}
