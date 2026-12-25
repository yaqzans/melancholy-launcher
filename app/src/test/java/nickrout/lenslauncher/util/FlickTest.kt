package nickrout.lenslauncher.util

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** "It will just keep opening apps instead of working": the whole point is that this cannot happen. */
class FlickTest {
    private val usual = Flick.Thumb()
    private fun go(deg: Float, dp: Float = 40f, ms: Long = 90, path: Float = dp * 1.05f, left: Boolean = false, thumb: Flick.Thumb? = usual): Int {
        val a = Math.toRadians(deg.toDouble()); val x = (cos(a) * dp).toFloat() * if (left) -1 else 1; val y = -(sin(a) * dp).toFloat()
        return Flick.read(ms, path, dp, x, y, left, thumb)
    }

    @Test
    fun aClearFlickIsItsDirection() {
        for (left in listOf(false, true)) for ((d, deg) in listOf(90f, 135f, 180f).withIndex()) for (off in -17..17) assertEquals("$deg $off", d, go(deg + off, left = left))
        assertEquals("between two: nothing", Flick.UNCLEAR, go(112.5f)); assertEquals(Flick.UNCLEAR, go(157.5f))
        for (deg in listOf(0f, 30f, 60f, 210f, 250f, 270f, 300f)) assertEquals("the wrong way: nothing ($deg)", Flick.UNCLEAR, go(deg))
    }

    @Test
    fun anythingSlowIsTheCrosshair() {
        val r = Random(5)
        repeat(20_000) {
            val ms = Flick.LIMIT_MS + 1 + r.nextInt(4000)
            val what = go(r.nextFloat() * 360, 9f + r.nextFloat() * 200, ms, 9f + r.nextFloat() * 400)
            assertEquals(Flick.AIM, what)
        }
        assertEquals("off: always the crosshair", Flick.AIM, go(90f, thumb = null))
    }

    @Test
    fun quickButClumsyOpensNothing() {
        assertEquals("too short", Flick.UNCLEAR, go(90f, dp = 15f)); assertEquals("crooked", Flick.UNCLEAR, go(90f, dp = 40f, path = 60f))
        assertEquals("a tap", Flick.TAP, go(90f, dp = 4f)); assertEquals("a tap that wobbles", Flick.TAP, go(200f, dp = 8f, ms = 200))
        assertEquals("a long press is not a tap", Flick.AIM, go(90f, dp = 2f, ms = 600))
        // a thumb that goes nowhere in particular, quickly: about as many directions are wrong as right, and most open nothing
        val r = Random(9); var opened = 0
        repeat(20_000) { if (go(r.nextFloat() * 360, r.nextFloat() * 60, 40L + r.nextInt(140), r.nextFloat() * 90) >= 0) opened++ }
        assertTrue("$opened of 20000", opened < 20_000 * 0.2)
    }

    /** Flicks as thumbs make them (6 to 9 degrees of spread, a pull towards the arc of the thumb), each way 3,000 times. */
    @Test
    fun wobblyThumbs() {
        for ((spread, lean) in listOf(6f to 0f, 8f to 6f, 9f to -6f)) {
            val r = java.util.Random(11); var right = 0; var wrong = 0; var none = 0
            for (d in 0..2) repeat(3000) {
                val got = go(floatArrayOf(90f, 135f, 180f)[d] + lean + r.nextGaussian().toFloat() * spread, 30f + r.nextFloat() * 40, 60L + r.nextInt(100))
                if (got == d) right++ else if (got >= 0) wrong++ else none++
            }
            println("FLICK spread $spread lean $lean: right ${100.0 * right / 9000} wrong ${100.0 * wrong / 9000} nothing ${100.0 * none / 9000}")
            assertTrue("a wrong app is rare: $wrong of 9000", wrong <= 9000 * (if (spread == 6f) 0.0005 else 0.007))
            assertTrue(right > 9000 * 0.85)
            // the same kind of thumb after the try-out, 200 of them: its lean is known
            var ok = 0; var bad = 0
            repeat(200) {
                val mine = Flick.learn((0..2).flatMap { d -> List(3) { Flick.Sample(d, 90, floatArrayOf(90f, 135f, 180f)[d] + lean + r.nextGaussian().toFloat() * spread) } }, emptyList())
                for (d in 0..2) repeat(50) { val got = go(floatArrayOf(90f, 135f, 180f)[d] + lean + r.nextGaussian().toFloat() * spread, 40f, 80, thumb = mine); if (got == d) ok++ else if (got >= 0) bad++ }
            }
            println("FLICK after the try-out: right ${ok / 300.0} wrong ${bad / 300.0}"); assertTrue("$bad", bad <= 30_000 * 0.003); assertTrue("$ok", ok >= 30_000 * 0.93)
        }
    }

    @Test
    fun yourThumbSetsTheLimits() {
        val me = (0..2).flatMap { d -> listOf(70L, 90L, 110L).map { Flick.Sample(d, it, floatArrayOf(100f, 142f, 186f)[d]) } }
        val t = Flick.learn(me, listOf(520L, 700L, 640L))
        assertArrayEquals("towards your thumb", floatArrayOf(96.5f, 140.6f, 185.3f), t.centres, 0.2f); assertEquals(200L, t.limitMs)
        assertTrue("under your quickest aim", Flick.learn(me, listOf(170L)).limitMs <= 102)
        // all three in one spot: that is no map, keep the usual one
        assertArrayEquals(floatArrayOf(90f, 135f, 180f), Flick.learn((0..2).flatMap { d -> List(3) { Flick.Sample(d, 80, 130f) } }, emptyList()).centres, 0.01f)
        val back = Flick.Thumb.of(t.save()); assertEquals(t.limitMs, back.limitMs); assertArrayEquals(t.centres, back.centres, 0f)
        for (bad in listOf("", "x", "9999;1,2,3", "150;1,2", "150;a,b,c")) assertEquals(Flick.LIMIT_MS, Flick.Thumb.of(bad).limitMs)
    }

    @Test
    fun theLastApp() {
        val apps = setOf("a", "b", "c"); val now = 1_000_000_000L; val lock = ""
        fun f(p: String) = p
        // each a second after the other, home the last of them, at [now]
        fun at(ms: Long, vararg seen: String) = LastApps.pick(LastApps.trailOf(seen.mapIndexed { i, p -> LastApps.Seen(now - (seen.size - 1 - i) * 1000L, p.ifEmpty { null }) }, apps, "home", now + ms), now + ms)?.pkg
        assertEquals("just out of b: the one before", "a", at(500, f("a"), f("home"), f("b"), f("home")))
        assertEquals("a while later: the last one", "b", at(70_000, f("a"), f("home"), f("b"), f("home")))
        assertEquals("locked in between: the last one", "b", at(500, f("a"), f("b"), f("home"), lock, f("home")))
        assertEquals("only one: that one", "a", at(500, f("a"), f("home"))); assertNull(at(500, f("home")))
        assertEquals("dialogs, permission pages and hidden things do not count", "a", at(500, f("a"), f("system"), f("b"), f("b"), f("permission"), f("home")))
        // out of b, an hour on home, a look at the launcher's settings: not "just out of b"
        val hour = listOf(LastApps.Seen(1, "a"), LastApps.Seen(2, "b"), LastApps.Seen(3, "home"), LastApps.Seen(3_600_000, "home"))
        assertEquals("b", LastApps.pick(LastApps.trailOf(hour, apps, "home", 3_600_100), 3_600_200)?.pkg); assertEquals(3L, LastApps.trailOf(hour, apps, "home", 3_600_100).leftAt)
        assertEquals("the same app twice is one app", "a", at(500, f("a"), f("b"), f("home"), f("b"), f("home")))
    }

    @Test
    fun theSpring() {
        for (hz in listOf(60, 90, 120)) for (speed in listOf(-4000f, 0f, 3000f, 9000f)) {
            val s = nickrout.lenslauncher.ui.Spring().apply { at = 300f; this.speed = speed; to = 1080f }
            var t = 0f; var furthest = 0f
            while (!s.step(1f / hz)) { t += 1f / hz; furthest = maxOf(furthest, s.at); assertTrue("comes to rest", t < 1.5f) }
            assertEquals(1080f, s.at); assertTrue("rests in $t s", t < 0.75f); if (speed <= 0f) assertTrue("no bounce past the edge: $furthest", furthest < 1080f * 1.02f)
        }
        val s = nickrout.lenslauncher.ui.Spring().apply { at = 0f; to = 1080f }; s.step(5f); assertTrue("a stall does not fling it", s.at in 0f..1080f)
    }

    @Test
    fun pullingAndPushing() {
        fun o(dp: Float, v: Float) = nickrout.lenslauncher.ui.HomePanels.opens(dp, v)
        fun c(dp: Float, v: Float) = nickrout.lenslauncher.ui.HomePanels.closes(dp, v)
        assertTrue(o(40f, 0f)); assertTrue("a short quick pull", o(22f, 600f)); assertFalse("a nudge", o(12f, 600f)); assertFalse(o(30f, 0f))
        assertFalse("pulled far, then pushed back", o(200f, -300f)); assertTrue(c(20f, 900f)); assertFalse(c(40f, 0f)); assertTrue(c(150f, 0f)); assertFalse(c(200f, -400f))
    }

    /** The main phone's own record: begun on 13 December at 1:08 am, which still counts as the 12th. */
    @Test
    fun itSaysHowFarItIsWithLearning() {
        val z = java.util.TimeZone.getTimeZone("Asia/Dhaka"); val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").apply { timeZone = z }; fun at(s: String) = f.parse(s)!!.time
        val start = at("2026-12-13 01:08"); val l = Suggestions.learningOn(start, at("2026-12-24 21:10"), z)!!
        assertEquals(13, l.day); assertEquals("2026-12-26 04:00", f.format(l.firstAt))
        assertNotNull(Suggestions.learningOn(start, at("2026-12-26 03:59"), z)); assertNull(Suggestions.learningOn(start, at("2026-12-26 04:01"), z)); assertNull(Suggestions.learningOn(0L, start, z))
        // exactly when the engine itself starts to speak
        val opens = mapOf("a" to (0..13).map { at("2026-12-13 12:00") + it * 86_400_000L })
        assertTrue(Habits.learn(opens, at("2026-12-26 03:00"), start, z).model == null); assertTrue(Habits.learn(opens, at("2026-12-26 05:00"), start, z).model != null)
    }
}
