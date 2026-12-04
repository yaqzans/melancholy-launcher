package nickrout.lenslauncher.ui

import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper

/**
 * TalkBack for the home grid. The grid is one custom-drawn view, so without this a screen reader sees nothing.
 * Every app becomes a virtual item: TalkBack reads its name, explore-by-touch finds it, double tap opens it.
 */
class GridAccessibility(private val grid: Host) : ExploreByTouchHelper(grid.view()) {

    /** What the grid view provides (implemented by LensView). */
    interface Host {
        fun view(): android.view.View
        fun appCount(): Int
        fun appLabel(index: Int): CharSequence
        fun appBounds(index: Int, out: RectF): Boolean
        fun appAt(x: Float, y: Float): Int
        fun openApp(index: Int)
    }

    override fun getVirtualViewAt(x: Float, y: Float): Int {
        val i = grid.appAt(x, y)
        return if (i >= 0) i else INVALID_ID
    }

    override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
        for (i in 0 until grid.appCount()) virtualViewIds.add(i)
    }

    override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
        node.contentDescription = grid.appLabel(virtualViewId)
        val r = RectF()
        if (!grid.appBounds(virtualViewId, r)) r.set(0f, 0f, 1f, 1f)
        @Suppress("DEPRECATION")
        node.setBoundsInParent(Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        node.isClickable = true
    }

    override fun onPopulateEventForVirtualView(virtualViewId: Int, event: android.view.accessibility.AccessibilityEvent) {
        event.contentDescription = grid.appLabel(virtualViewId)
    }

    override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
            grid.openApp(virtualViewId)
            return true
        }
        return false
    }
}
