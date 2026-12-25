package nickrout.lenslauncher.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import nickrout.lenslauncher.R
import nickrout.lenslauncher.util.Aim
import nickrout.lenslauncher.util.Settings

/** Settings › Magnifier › Your speed: how fast and how surely you reach an app, from your own last opens (util/Aim.kt). */
class SpeedActivity : AppCompatActivity() {

    private lateinit var page: PanelPage

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = Settings(this).nightMode
        super.onCreate(savedInstanceState)
        page = PanelPage(this, R.string.setting_speed)
    }

    override fun onResume() {
        super.onResume()
        Aim.read(this) { if (!isDestroyed) show(it) }
    }

    internal fun show(all: List<Aim.Try>) {
        page.clear()
        page.note(getString(R.string.speed_note))
        val opens = all.count { it.end == Aim.End.OPENED }
        if (opens < Aim.ENOUGH) page.note(getString(R.string.speed_early, Aim.ENOUGH, opens), 10)
        else {
            for ((how, name) in listOf(Aim.How.JOYSTICK to R.string.speed_joystick, Aim.How.FINGER to R.string.speed_finger,
                Aim.How.FLICK to R.string.speed_flick, Aim.How.TAP to R.string.speed_tap)) {
                val s = Aim.sum(all, how)
                if (s.opens == 0) continue
                page.heading(name)
                val card = page.card()
                if (how == Aim.How.JOYSTICK || how == Aim.How.FINGER) // a flick or a tap is quick by nature: only whether it was right says something
                    page.row(card, getString(R.string.speed_time), getString(R.string.speed_time_line), state = seconds(this, s.typicalMs), good = true)
                page.row(card, getString(R.string.speed_wrong), getString(R.string.speed_wrong_line), state = getString(R.string.speed_of, s.wrong, s.opens))
                if (s.nothing > 0) page.row(card, getString(R.string.speed_nothing), getString(R.string.speed_nothing_line),
                    state = resources.getQuantityString(R.plurals.speed_times, s.nothing, s.nothing))
                if (s.leaned > 0) page.row(card, getString(R.string.speed_leaned), getString(R.string.speed_leaned_line,
                    if (s.leanedWrong == 0) getString(R.string.speed_leaned_right) else resources.getQuantityString(R.plurals.speed_leaned_wrong, s.leanedWrong, s.leanedWrong)),
                    state = resources.getQuantityString(R.plurals.speed_times, s.leaned, s.leaned))
            }
        }
        page.buttons(R.string.speed_tune to { startActivity(Intent(this, ThumbTestActivity::class.java)) },
            R.string.speed_again to if (all.isEmpty()) null else ({
                AlertDialog.Builder(this).setMessage(R.string.speed_again_ask)
                    .setPositiveButton(R.string.speed_again) { _, _ -> Aim.clear(this); show(emptyList()) }
                    .setNegativeButton(android.R.string.cancel, null).show()
                Unit
            }))
    }

    fun interface Words { fun say(words: String) }

    companion object {
        private fun seconds(c: Context, ms: Long) = c.getString(R.string.speed_seconds, ms / 1000f)

        /** One line for the row in Settings: "Joystick 0.9 s, finger 0.7 s". */
        @JvmStatic
        fun shortly(c: Context, then: Words) = Aim.read(c) { all ->
            val j = Aim.sum(all, Aim.How.JOYSTICK)
            val f = Aim.sum(all, Aim.How.FINGER)
            val js = j.opens >= Aim.ENOUGH
            val fs = f.opens >= Aim.ENOUGH
            then.say(when {
                js && fs -> c.getString(R.string.speed_short_both, seconds(c, j.typicalMs), seconds(c, f.typicalMs))
                js -> c.getString(R.string.speed_short_joystick, seconds(c, j.typicalMs))
                fs -> c.getString(R.string.speed_short_finger, seconds(c, f.typicalMs))
                all.isNotEmpty() -> c.getString(R.string.speed_short_some, all.size) // flicks and taps, or not enough yet for a time
                else -> c.getString(R.string.speed_none)
            })
        }
    }
}
