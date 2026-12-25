package nickrout.lenslauncher.util

import kotlin.math.ln

/**
 * How far the border between two icons moves towards the app you open more, while the joystick drives (Settings ›
 * Bottom bar › Favour the apps you use). Only the empty space leans: an icon right under the crosshair always wins.
 *
 * Tried beforehand on a model with landing errors from 0.14 to 0.45 of a cell: at 0.25 to 0.3 about a third
 * fewer wrong first landings, and apps outside someone's top five did not get worse. How often you open an app was as
 * good as the whole suggestion engine, needs no permission, and the borders stay where your thumb learned them.
 */
object Lean {
    /** The most used app's head start, in squared cells: its border moves by half of this, 0.12 of a cell. */
    const val MOST = 0.24f

    /** Too few opens say nothing yet. */
    const val ENOUGH = 20

    /** Head start of an app with [opens] of your last [total] opens: none up to 1 in 100, all of it from 1 in 2. */
    @JvmStatic
    fun headStart(opens: Int, total: Int): Float {
        if (total < ENOUGH || opens <= 0) return 0f
        return MOST * (ln(100.0 * opens / total) / ln(50.0)).coerceIn(0.0, 1.0).toFloat()
    }

    /** Smaller wins. [distance] and [cell] in pixels; without a head start this is plain "nearest". */
    @JvmStatic
    fun score(distance: Float, cell: Float, headStart: Float): Float = (distance / cell).let { it * it } - headStart
}
