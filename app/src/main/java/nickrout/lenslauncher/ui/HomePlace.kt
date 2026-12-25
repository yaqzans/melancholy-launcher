package nickrout.lenslauncher.ui

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** Puts a practice joystick exactly where the real one is: home reaches under the navigation bar, other screens may not. */
internal object HomePlace {
    fun keep(root: ViewGroup, joystick: View, bottom: Int) {
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val at = IntArray(2)
            root.getLocationOnScreen(at)
            val size = android.graphics.Point()
            @Suppress("DEPRECATION")
            root.display?.getRealSize(size) ?: return@addOnLayoutChangeListener
            val under = (size.y - (at[1] + root.height)).coerceAtLeast(0) // how much of the screen is below this page
            val lp = joystick.layoutParams as FrameLayout.LayoutParams
            val want = (bottom - under).coerceAtLeast(0)
            if (lp.bottomMargin != want) { lp.bottomMargin = want; joystick.post { joystick.layoutParams = lp } }
        }
    }
}
