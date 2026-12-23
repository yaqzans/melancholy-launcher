package nickrout.lenslauncher.util

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.os.Build

/**
 * Ink for things drawn straight on the wallpaper (clock, hairlines, names, rings): off-white on dark wallpapers,
 * graphite on light ones, so Pollex stays legible whatever the wallpaper is (aesthetic-usability, contrast).
 */
object Ink {
    const val LIGHT = 0xFFF5F5F7.toInt() // on dark wallpapers
    const val DARK = 0xFF24221F.toInt()  // on light wallpapers

    /** True if the home wallpaper is light enough that dark text reads better. */
    @JvmStatic
    fun isLightWallpaper(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
        return try {
            val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            } else {
                luminance(colors.primaryColor.toArgb()) > 0.6f
            }
        } catch (e: Exception) {
            false // no wallpaper access or a live wallpaper without colours: assume dark
        }
    }

    /** The same question for a photo not set yet (the wallpaper preview), answered the way the system will. */
    @JvmStatic
    fun isLightPhoto(photo: android.graphics.Bitmap): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return (WallpaperColors.fromBitmap(photo).colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false // home assumes dark there, whatever is set
        return luminance(WallpaperColors.fromBitmap(photo).primaryColor.toArgb()) > 0.6f
    }

    @JvmStatic
    fun inkFor(lightWallpaper: Boolean): Int = if (lightWallpaper) DARK else LIGHT

    /** Recolour paints to [ink], keeping each paint's own transparency. */
    @JvmStatic
    fun recolor(ink: Int, vararg paints: Paint) {
        for (p in paints) {
            val a = p.alpha
            p.color = ink
            p.alpha = a
        }
    }

    @JvmStatic
    fun luminance(c: Int): Float =
        (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f
}
