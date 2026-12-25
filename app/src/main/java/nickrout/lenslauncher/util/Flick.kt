package nickrout.lenslauncher.util

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * What a touch on the joystick was: a tap, a flick in one of three directions, or aiming with the crosshair.
 *
 * Done poorly it would keep opening apps nobody asked for, so a flick has to pass every test here,
 * and a quick touch that fails one opens nothing at all:
 *  - quick: down and up within [Thumb.limitMs] (0.2 s until your own thumb is measured). Nobody can aim in that time:
 *    the magnifier has hardly opened. Anything slower is the crosshair, exactly as without this feature. The limit is
 *    generous on purpose: were it tight, a lazy flick would count as aiming and open whatever is under the crosshair;
 *  - far enough: [MIN_DP], well past the wobble of a tap;
 *  - straight: the way travelled is hardly longer than the straight line;
 *  - clear: within [HALF] degrees of one of the three directions, with a gap between them where nothing opens.
 *
 * Three directions, not four: for many people three apps are more than half of all opens and a fourth adds little, and three
 * fit 45 degrees apart in the quarter circle a thumb in the corner can reach.
 */
object Flick {
    const val AIM = -3
    const val TAP = -2
    /** Quick, but not clearly a flick: opens nothing, shows the directions. */
    const val UNCLEAR = -1

    const val DIRECTIONS = 3
    const val LIMIT_MS = 200L
    const val TAP_MS = 250L
    const val TAP_DP = 9f
    const val MIN_DP = 22f
    const val STRAIGHT = 1.2f
    const val HALF = 18f

    /** Degrees: 90 is up, 180 is inwards (left for the right hand, right for the left hand). */
    private val USUAL = floatArrayOf(90f, 135f, 180f)

    /** How quick your flicks are and where your thumb's three directions really point, from the try-out. */
    class Thumb(val limitMs: Long = LIMIT_MS, val centres: FloatArray = USUAL.copyOf()) {
        fun save(): String = "$limitMs;" + centres.joinToString(",")

        companion object {
            @JvmStatic
            fun of(saved: String): Thumb = try {
                val (ms, c) = saved.split(';')
                val f = c.split(',').map { it.toFloat() }.toFloatArray()
                require(f.size == DIRECTIONS && ms.toLong() in 80..260)
                Thumb(ms.toLong(), f)
            } catch (e: Exception) { Thumb() }
        }
    }

    /** The angle of a move, as [USUAL] counts it. */
    fun angle(dx: Float, dy: Float, leftHanded: Boolean): Float {
        val a = Math.toDegrees(atan2(-dy.toDouble(), (if (leftHanded) -dx else dx).toDouble())).toFloat()
        return if (a < -90f) a + 360f else a // straight in, a hair downwards, is still in (181, not -179)
    }

    /** [path] is the whole way travelled, [furthest] the furthest point from the start; both, and dx and dy, in dp. */
    @JvmStatic
    fun read(ms: Long, path: Float, furthest: Float, dx: Float, dy: Float, leftHanded: Boolean, thumb: Thumb?): Int {
        if (furthest < TAP_DP) return if (ms <= TAP_MS) TAP else AIM
        if (thumb == null || ms > thumb.limitMs) return AIM
        val straight = hypot(dx, dy)
        if (straight < MIN_DP || path > straight * STRAIGHT) return UNCLEAR
        return direction(angle(dx, dy, leftHanded), thumb)
    }

    /** Which direction this angle clearly is, or UNCLEAR between two of them. */
    fun direction(a: Float, thumb: Thumb): Int {
        val near = thumb.centres.indices.minByOrNull { abs(thumb.centres[it] - a) } ?: return UNCLEAR
        val gap = thumb.centres.indices.filter { it != near }.minOf { abs(thumb.centres[it] - thumb.centres[near]) }
        return if (abs(thumb.centres[near] - a) <= minOf(HALF, gap / 2f - 4f)) near else UNCLEAR
    }

    // ---- the try-out: your own thumb

    class Sample(val direction: Int, val ms: Long, val angle: Float)

    /**
     * Your limits from [flicks] you were asked for and how long you took to [aims]. The time limit stays well under your
     * quickest aim; the directions lean the way your thumb does.
     */
    fun learn(flicks: List<Sample>, aims: List<Long>): Thumb {
        val centres = USUAL.copyOf()
        // three flicks a side are too few to trust one by one (tried on thousands of made-up thumbs: that made a straight
        // thumb worse). What all nine have in common is solid: how far your thumb leans. Each side then moves a little more
        val off = flicks.map { it.direction to (it.angle - USUAL[it.direction]).coerceIn(-35f, 35f) }
        if (off.size >= 6) {
            val lean = median(off.map { it.second }.sorted())
            val own = List(DIRECTIONS) { d -> off.filter { it.first == d }.map { it.second - lean }.let { l -> if (l.size < 2) 0f else l.average().toFloat() } }
            // the sides disagree wildly: those were not flicks at what was asked, keep the usual map
            if (own.maxOf { abs(it) } <= 22f) for (d in 0 until DIRECTIONS) centres[d] = USUAL[d] + 0.8f * lean + 0.3f * own[d]
        }
        val quick = flicks.map { it.ms }.sorted()
        var limit = if (quick.isEmpty()) LIMIT_MS else (quick[(quick.size - 1) * 9 / 10] * 1.6).toLong().coerceIn(LIMIT_MS, 260L)
        aims.minOrNull()?.let { limit = minOf(limit, it * 6 / 10) }
        return Thumb(limit.coerceIn(80L, 260L), centres)
    }

    private fun median(l: List<Float>) = if (l.size % 2 == 1) l[l.size / 2] else (l[l.size / 2 - 1] + l[l.size / 2]) / 2f

    // ---- which app is where

    /** The three apps (identifiers), "" where there is none. */
    @JvmStatic
    fun apps(s: Settings): List<String> = s.getString(Settings.KEY_FLICK_APPS).split('|').let { l -> List(DIRECTIONS) { l.getOrElse(it) { "" } } }

    @JvmStatic
    fun setApps(s: Settings, ids: List<String>) = s.save(Settings.KEY_FLICK_APPS, List(DIRECTIONS) { ids.getOrElse(it) { "" } }.joinToString("|"))

    @JvmStatic
    fun thumb(s: Settings): Thumb? = if (s.getBoolean(Settings.KEY_FLICK) && apps(s).any { it.isNotEmpty() }) Thumb.of(s.getString(Settings.KEY_FLICK_THUMB)) else null
}
