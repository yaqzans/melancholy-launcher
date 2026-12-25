package nickrout.lenslauncher.ui

import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * The strip behind the clock and the battery, in the page's own colour and above everything in it. Android painted it until
 * 14; from 15 on it is see-through, and a search box that scrolls away stayed visible under the clock.
 */
object BarCover {
    @JvmStatic
    fun on(page: ViewGroup, colour: Int) {
        val cover = ColorDrawable(colour)
        page.overlay.add(cover)
        page.addOnLayoutChangeListener { v, left, _, right, _, _, _, _, _ ->
            val top = ViewCompat.getRootWindowInsets(v)?.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())?.top ?: 0
            cover.setBounds(0, 0, right - left, top)
        }
    }
}
