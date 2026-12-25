package nickrout.lenslauncher.util

import nickrout.lenslauncher.util.Answers.Answer
import nickrout.lenslauncher.util.Ask.What
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Asking for something in the search: what is meant, and as important, what is not. */
class AskTest {
    private val apps = listOf("Facebook", "Facebook Lite", "Messenger", "Instagram", "YouTube", "YouTube Music", "WhatsApp", "Phone", "Phone Duel", "Clock", "Calculator", "Google", "Google Maps",
        "My Airtel", "TikTok", "Chrome", "Settings", "Daraz", "Limit", "Home", "The Score").map { Ask.Named(it, "p." + it.lowercase().replace(" ", ""), it) }

    private fun said(q: String) = Ask.read(q, apps).map { w -> listOfNotNull(w.what.name, w.app?.label, if (w.minutes > 0) "${w.minutes}${if (w.weekly) "w" else ""}" else null, if (w.way >= 0) "way${w.way}" else null).joinToString(" ") }

    @Test
    fun whatIsAskedForIsUnderstood() {
        val want = mapOf(
            "hide facebook" to "HIDE Facebook", "please hide the instagram app" to "HIDE Instagram", "hide insta" to "HIDE Instagram", "hide tiktok from home" to "HIDE TikTok",
            "unhide messenger" to "SHOW Messenger", "bring back whatsapp" to "SHOW WhatsApp", "show daraz" to "SHOW Daraz",
            "limit instagram 30 minutes" to "LIMIT Instagram 30", "limit instagram to 1 hour a day" to "LIMIT Instagram 60", "youtube 45 min" to "LIMIT YouTube 45",
            "only an hour of tiktok" to "LIMIT TikTok 60", "limit youtube 5 hours a week" to "LIMIT YouTube 300w", "instagram 1h30" to "LIMIT Instagram 90", "limit tiktok half an hour" to "LIMIT TikTok 30",
            "remove limit from instagram" to "NO_LIMIT Instagram", "no limit youtube" to "NO_LIMIT YouTube", "unlimit youtube" to "NO_LIMIT YouTube",
            "block instagram" to "FOCUS Instagram", "add tiktok to focus" to "FOCUS TikTok", "unblock instagram" to "NO_FOCUS Instagram", "remove tiktok from focus hours" to "NO_FOCUS TikTok",
            "pin chrome" to "STAR Chrome", "make whatsapp a favourite" to "STAR WhatsApp", "unpin chrome" to "UNSTAR Chrome", "remove chrome from favourites" to "UNSTAR Chrome",
            "put phone on flick up" to "FLICK Phone way0", "flick left messenger" to "FLICK Messenger way2", "add phone to flick" to "FLICK Phone", "add phone to joystick" to "FLICK Phone", "take phone off flick" to "NO_FLICK Phone",
            "uninstall facebook lite" to "UNINSTALL Facebook Lite", "delete daraz" to "UNINSTALL Daraz", "clear cache whatsapp" to "INFO WhatsApp", "app info chrome" to "INFO Chrome",
            "hide facbook" to "HIDE Facebook", "undo" to "UNDO", "undo last change" to "UNDO", "put it back" to "UNDO", "what did i change?" to "UNDO", "hide my airtel" to "HIDE My Airtel", "hide the score" to "HIDE The Score",
        )
        val wrong = want.filter { (q, w) -> said(q).firstOrNull() != w }.map { "${it.key} -> ${said(it.key)}, not ${it.value}" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertEquals(listOf("LIMIT Instagram 30", "LIMIT Instagram 60"), said("limit instagram"))
        assertEquals(listOf("HIDE Facebook", "UNINSTALL Facebook"), said("remove facebook"))
        assertEquals("both, the shorter name first", listOf("HIDE YouTube", "HIDE YouTube Music"), said("hide youtu"))
    }

    /** An app whose name reads like a wish is an app. */
    @Test
    fun namesThatReadLikeWishes() {
        val odd = listOf("Block Blast", "Blast", "10 Minute School", "School", "Pin Star", "Hide Photos", "Photos", "Limit", "Focus To-Do", "Timer Plus").map { Ask.Named(it, it, it) }
        for (q in listOf("block", "block b", "block blast", "10 minute sch", "10 minute school", "hide photos", "pin star", "focus to")) assertTrue("$q ${Ask.read(q, odd)}", Ask.read(q, odd).isEmpty())
        assertEquals(What.FOCUS, Ask.read("block school", odd).first().what); assertEquals(What.HIDE, Ask.read("hide block blast", odd).first().what)
    }

    @Test
    fun aSearchIsNotAWish() {
        for (q in listOf("", "hide", "dark mode", "hide an app", "how do i hide an app", "limit", "daily limits", "flick to open", "flick to cancel", "how do i choose the flick apps", "joystick speed", "focus hours", "focus code",
            "favourite ring", "favourite mark", "instagram", "facebook", "10 min timer", "clear usage data", "show the tour again", "undo button", "permissions", "block apps", "what is the green ring", "youtube music"))
            assertTrue("$q -> ${said(q)}", said(q).isEmpty())
    }

    /** "Don't" turns it round, and something inside an app is not the app. */
    @Test
    fun notTheOppositeAndNotTooMuch() {
        val want = mapOf("dont hide facebook" to "SHOW Facebook", "stop hiding facebook" to "SHOW Facebook", "don't want to see tiktok" to "HIDE TikTok", "do not limit instagram" to "NO_LIMIT Instagram", "stop limiting youtube" to "NO_LIMIT YouTube",
            "dont limit instagram 30 min" to "NO_LIMIT Instagram", "dont block instagram" to "NO_FOCUS Instagram", "dont pin chrome" to "UNSTAR Chrome", "remove tiktok from my home screen" to "HIDE TikTok", "delete tiktok now" to "UNINSTALL TikTok", "please get rid of the daraz app" to "UNINSTALL Daraz", "delete tiktok pls" to "UNINSTALL TikTok", "uninstall facebook thanks" to "UNINSTALL Facebook", "uninstall tiktok i hate it" to "UNINSTALL TikTok")
        val wrong = want.filter { (q, w) -> said(q).firstOrNull() != w }.map { "${it.key} -> ${said(it.key)}, not ${it.value}" }; assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        for (q in listOf("delete facebook messages", "delete facebook account", "delete chats in messenger", "delete alarm clock", "remove youtube ads", "remove password from phone", "dont delete facebook", "do not uninstall daraz", "delete whatsapp photos")) assertTrue("$q -> ${said(q)}", said(q).isEmpty())
    }

    @Test
    fun commasTheWayPeopleWriteThem() {
        val want = mapOf("2,5 * 4" to "2.5 × 4 = 10", "12,50 + 3" to "12.50 + 3 = 15.5", "1,00,000+5" to "100000 + 5 = 100005", "12,34,567 - 7" to "1234567 − 7 = 1234560", "1,200.50 + 3" to "1200.50 + 3 = 1203.5", "1,000,000/2" to "1000000 ÷ 2 = 500000",
            "5,5 kg to lb" to "5.5 kg = 12.13 lb", "1,000 g to kg" to "1000 g = 1 kg", "0,125 kg to g" to "0.125 kg = 125 g", "0,5 + 1" to "0.5 + 1 = 1.5", "0,125*2" to "0.125 × 2 = 0.25")
        val wrong = want.filter { (q, w) -> answer(q) != w }.map { "${it.key} -> ${answer(it.key)}, not ${it.value}" }; assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        for (q in listOf("1,2,3", "1,2,3+4", "10,20")) assertNull("$q -> ${answer(q)}", answer(q))
    }

    @Test
    fun aSkipForHeadphonesAlsoMeansYourOwnPair() {
        assertTrue(Suggestions.covers(Habits.Why.HEADPHONES, Habits.Why.DEVICE)); assertTrue(Suggestions.covers(Habits.Why.CALL, Habits.Why.CALL))
        assertTrue(!Suggestions.covers(Habits.Why.DEVICE, Habits.Why.HEADPHONES) && !Suggestions.covers(Habits.Why.HEADPHONES, Habits.Why.CHARGING))
    }

    private fun answer(q: String, now: Int = 14 * 60) = when (val a = Answers.read(q, now)) {
        is Answer.Sum -> a.words; is Answer.Timer -> "timer ${Answers.spanText(a.seconds)}"; is Answer.Alarm -> "alarm ${Answers.clockText(a.hour, a.minute)}"; null -> null }

    @Test
    fun sumsTimersAndAlarms() {
        val want = mapOf("12*7" to "12 × 7 = 84", "12 x 7" to "12 × 7 = 84", "2+2*3" to "2 + 2 × 3 = 8", "(2+2)*3" to "(2 + 2) × 3 = 12", "15% of 240" to "15% of 240 = 36", "240 + 15%" to "240 + 15% = 276", "200-10%" to "200 − 10% = 180",
            "10/4" to "10 ÷ 4 = 2.5", "1/3" to "1 ÷ 3 = 0.33333333", "0.1+0.2" to "0.1 + 0.2 = 0.3", "2^10" to "2^10 = 1024", "what is 45 times 3" to "45 × 3 = 135", "1,200 + 300" to "1200 + 300 = 1500", "5 - 8" to "5 − 8 = -3", "১২*৭" to "12 × 7 = 84",
            "5 km in miles" to "5 km = 3.11 miles", "70 kg to lbs" to "70 kg = 154.32 lb", "100 f to c" to "100 °F = 37.78 °C", "6 feet in cm" to "6 feet = 182.88 cm",
            "timer 10" to "timer 10 min", "timer 10 min" to "timer 10 min", "10 minute timer" to "timer 10 min", "set a timer for 1 hour 30 minutes" to "timer 1 h 30 min", "timer 90 seconds" to "timer 1 min 30 s", "remind me in half an hour" to "timer 30 min",
            "alarm 6:30 am" to "alarm 6:30 am", "alarm 6 30 pm" to "alarm 6:30 pm", "wake me up at 6" to "alarm 6:00 am", "set an alarm for 7" to "alarm 7:00 pm", "alarm at 1" to "alarm 1:00 am", "alarm 18:45" to "alarm 6:45 pm", "alarm 12 am" to "alarm 12:00 am", "5:45 am alarm" to "alarm 5:45 am")
        val wrong = want.filter { (q, w) -> answer(q) != w }.map { "${it.key} -> ${answer(it.key)}, not ${it.value}" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun ordinarySearchesGetNoAnswer() {
        for (q in listOf("7", "2048", "1xbet", "9gag", "01712-345678", "01712345678", "24/12/2026", "2026-12-24", "alarm", "timer", "4/0", "5+", "+5", "mp3", "8 ball pool", "alarm 25", "360 camera", "1945 air force", "(5", "5 km", "5 kg in km", "h", "minute timer pro app"))
            assertNull("$q -> ${answer(q)}", answer(q))
    }

    @Test
    fun appsByWhatTheyAreFor() {
        fun first(q: String) = AppWords.purposes(q).firstOrNull()?.named.orEmpty()
        assertTrue("ubercab" in first("taxi")); assertTrue("ubercab" in first("i need a ride")); assertTrue("bkash" in first("pay")); assertTrue("bkash" in first("send money").ifEmpty { first("money") })
        assertTrue("spotify" in first("music")); assertTrue("foodpanda" in first("hungry")); assertTrue("whatsapp" in first("chat")); assertTrue("spotify" in first("musi"))
        val ride = AppWords.PURPOSES.first { "taxi" in it.words }.named; for (p in listOf("com.ubercab", "com.pathao.user", "com.olacabs.customer".replace("olacabs", "ola"))) assertTrue(p, AppWords.isNamed(p, ride))
        for (p in listOf("com.zeptolab.ctr.ads", "com.paradyme.solarsmash", "com.x.floatingsandbox", "com.grabble.y".replace("grabble", "egrabx"))) assertTrue("$p is no taxi", !AppWords.isNamed(p, ride))
        assertTrue(AppWords.isNamed("com.android.deskclock", listOf("clock"))); assertTrue(AppWords.isNamed("com.tencent.mm", listOf("tencent.mm")))
        for (q in listOf("", "m", "mu", "xyz", "the", "green ring", "play store and more things")) assertTrue(q, AppWords.purposes(q).isEmpty())
        assertTrue("every word used once per purpose", AppWords.PURPOSES.all { p -> p.words.all { it == it.lowercase() && it.length > 1 } })
    }

    /** Ninety things typed by someone who had not seen the rules: the honest measure. Doing the wrong thing counts, and offering something for a plain search counts double. */
    @Test
    fun wishesByAStranger() = wishes("wishes.tsv")

    /** Written after the rules had been tuned on the first list. */
    @Test
    fun wishesByASecondStranger() = wishes("wishes-2.tsv")

    /** And a third, after that. */
    @Test
    fun wishesByAThirdStranger() = wishes("wishes-3.tsv")

    private fun wishes(file: String) {
        val home = listOf("Facebook", "Messenger", "Instagram", "YouTube", "YouTube Music", "WhatsApp", "Phone", "Clock", "Calculator", "Google", "Google Maps", "TikTok", "Chrome", "Daraz", "Spotify", "Netflix", "Telegram", "Gmail", "Photos", "Settings", "Snapchat", "Uber").map { Ask.Named(it, it, it) }
        fun got(q: String): String {
            Ask.read(q, home).firstOrNull()?.let { w -> return listOfNotNull(w.what.name, w.app?.label, if (w.minutes > 0) "${w.minutes}${if (w.weekly) "w" else ""}" else null, if (w.way >= 0) "way${w.way}" else null).joinToString(" ") }
            return when (val a = Answers.read(q, 14 * 60)) { is Answer.Sum -> "SUM ${a.value}"; is Answer.Timer -> "TIMER ${a.seconds}"; is Answer.Alarm -> "ALARM ${a.hour}:%02d".format(a.minute); null -> "NONE" }
        }
        val lines = javaClass.classLoader!!.getResource(file)!!.readText().trim().lines().map { it.trim().split('\t') }
        val missed = lines.filter { (q, want) -> got(q) != want }
        println("SAY $file: ${lines.size - missed.size} of ${lines.size}")
        println(missed.joinToString("\n") { "SAY MISSED ${it[0]} (${it[1]}) -> ${got(it[0])}" })
        assertTrue("a plain search must not offer anything: ${missed.filter { it[1] == "NONE" }}", missed.none { it[1] == "NONE" })
        assertTrue("too many misses: ${missed.size} of ${lines.size}", missed.size <= lines.size * 3 / 10)
    }
}
