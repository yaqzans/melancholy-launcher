package nickrout.lenslauncher.util

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.PowerManager

/** Calm technology: with Battery saver on or system animations turned off, Pollex keeps its own motion minimal. */
object Motion {
    @JvmStatic
    fun reduced(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()
    }
}
