package nickrout.lenslauncher.util

/**
 * "hide facebook", "limit instagram 30 minutes", "put phone on flick up", "undo": what a search asks to have done. Word rules
 * only, no language model. Nothing happens here: a [Wish] becomes one row that says exactly what a tap on it will do.
 */
object Ask {

    enum class What { HIDE, SHOW, LIMIT, NO_LIMIT, FOCUS, NO_FOCUS, STAR, UNSTAR, FLICK, NO_FLICK, UNINSTALL, INFO, UNDO }

    data class Named(val label: String, val pkg: String, val id: String)

    /** [way] = the flick's direction (0 up, 1 between, 2 sideways), -1 when none was said. */
    data class Wish(val what: What, val app: Named? = null, val minutes: Int = 0, val weekly: Boolean = false, val way: Int = -1)

    private val UNDO = Regex("^(undo|revert|last change|undo (that|it|this|last|the last|my last|that last)( (change|one|thing|setting))?|(cancel|revert|reverse) (that|it|this|((the |my |that )?last( (change|one|thing|setting))?))|take (it|that) back|(put|change|bring|turn) (it|that|everything) back|go back to (before|how it was)|what (did i|have i) (just )?changed?|what changed)$")
    private val WEEKLY = Regex("\\b(a|per|each|every|the) week\\b|\\bweekly\\b|/ ?week\\b")
    private val DAILY = Regex("\\b(a|per|each|every|the) day\\b|\\bdaily\\b|/ ?day\\b|\\btoday\\b")
    private val AWAY = Regex("\\b(remove|delete|no|clear|without|end|cancel|stop|drop|off|out|from|take)\\b")
    private val LIMIT = Regex("\\b(time )?(limits?|limited|limiting|cap)\\b")
    private val UNLIMIT = Regex("\\b(unlimit|unlimited)\\b")
    private val FLICK = Regex("\\b(flicks?|flicking)\\b")
    private val QUESTION = Regex("^(how|what|whats|where|why|when|which|who|can i|is there|does|do i)\\b") // asks, does not want it done
    private val STICK = Regex("\\b(joystick|joystik|stick)\\b")
    private val PUTTING = Regex("\\b(put|add|set|assign|choose|use|make)\\b")
    private val UNHIDE = Regex("\\b(unhide|un hide|unhidden|bring back|show again|get back)\\b")
    private val HIDE = Regex("\\b(hide|hides|hiding|hidden|hid|put away|make (?=.*\\binvisible\\b)|invisible|(dont|don't|do not) (want to|wanna) see|never show|(dont|don't|do not) show|(make (?=.*\\bdisappear\\b))|disappear|vanish|out of sight)\\b")
    private val UNBLOCK = Regex("\\b(unblock|un block|unpause|allow)\\b")
    private val BLOCK = Regex("\\b(block|blocks|blocked|blocking|pause|paused|distracting|distracts? me|distraction)\\b")
    private val NOT = Regex("\\b(dont|don't|do not|stop|never|no longer)\\b")
    private val NO_JUST_BEFORE = Regex("\\b(dont|don't|do not|stop|never|no longer)( (want to|wanna|need to|ever|please))? $") // "don't hide", not "i never use it, hide"
    private val STUDY = Regex("\\b(during|while|when|at|in|for)\\b.*\\b(study|studying|studies|work|working|class|classes|exams?|school|office)\\b")
    private val STOP = Regex("\\b(stop|no|dont|don't|not|shouldnt|shouldn't|cant|can't)\\b")
    private val AGAIN = Regex("\\b(show|bring|get|want|put)\\b(?=.*\\b(again|back)\\b)")
    private val BACK = Regex("\\b(again|back|by mistake|by accident|accidentally)\\b")
    private val TIMER = Regex("\\b(daily )?timer\\b")
    private val ON_STICK = Regex("\\b(on|to) (the |my )?joystick\\b")
    private val FOCUS = Regex("\\b(focus|focusing|focussing)( hours| mode| apps?)?\\b")
    private val ICON = Regex("\\bicon\\b")
    private val UNSTAR = Regex("\\b(unfavou?rite|unpin|unstar|un pin)\\b")
    private val STAR = Regex("\\b(favou?rites?|favs?|star|pin)\\b")
    private val ERASE = Regex("\\b(uninstall?|un install|unistall?|delete|erase|deinstall|get rid of)\\b")
    private val GONE = Regex("\\b(completely|forever|permanently|entirely|from (my |the |this )?phone)\\b")
    private val REMOVE = Regex("\\b(remove|take off|take away|throw out)\\b")
    private val INFO = Regex("\\b(app info|info|information|details|clear cache|cache|clear data|storage|force stop|force close|permissions?)\\b")
    private val NOT_LIMIT = Regex("\\b(timer|alarm|remind|wake|countdown)\\b")
    private val SMALL = ("the my a an to of for from on in at app apps please just only max maximum most every day per me i want need can you could make set put add home screen list " +
        "it and with time use using again up down left right side sideways between middle diagonal corner take off out as this is be its favourite favourites favorites limit limits not than more").split(' ').toSet()

    @JvmStatic
    fun isUndo(query: String): Boolean = plain(query).let { t -> UNDO.matches(t) || UNDO.matches(AS_IT_WAS.replace(CHAT.replace(t, ""), "")) }

    // small talk around it says nothing: "oops", "no wait", "please"
    private val CHAT = Regex("^((oops|ops|no wait|no no|wait|sorry|please|pls|plz|ok|okay|hey|ugh|hmm|can you|could you|i want to|i wanna|i need to) )+(?=\\w+ \\w)")
    private val AS_IT_WAS = Regex(" (how|like|the way|as) (it|things) (was|were)( before)?$")

    private fun plain(query: String) = Answers.plain(query).replace("’", "'").replace(Regex("[,;:!?\"()]+|\\.+(?=\\s|$)"), " ").replace(Regex("\\s+"), " ").trim()

    private val VERBS = listOf("hide", "unhide", "limit", "block", "unblock", "pause", "uninstall", "delete", "remove", "favourite", "favorite", "flick")

    // "hdie", "blok", "delet": the letters of the word swapped, or one missing or too many, with the same first letter. Never another letter
    // in its place, which makes other words ("ride")
    private fun mend(word: String): String {
        if (word.length < 4 || word in VERBS) return word
        return VERBS.firstOrNull { v -> v[0] == word[0] && ((v.length == word.length && v.toSortedSet() == word.toSortedSet() && SettingsMatch.edits(v, word) == 1) ||
            (v.length >= 5 && kotlin.math.abs(v.length - word.length) == 1 && SettingsMatch.edits(v, word) == 1)) } ?: word
    }

    /** What [query] asks for, best first; empty when it is only a search. */
    @JvmStatic
    fun read(query: String, apps: List<Named>): List<Wish> {
        var t = plain(query)
        if (t.length < 4 || t.length > 80) return emptyList()
        if (isUndo(query)) return listOf(Wish(What.UNDO))
        if (QUESTION.containsMatchIn(t) && !INFO.containsMatchIn(t)) return emptyList()
        if (apps.any { it.label.lowercase().startsWith(t) }) return emptyList() // "block blast", "10 minute school": that is an app's name
        t = CHAT.replace(t, "").split(' ').joinToString(" ") { mend(it) }
        val span = Answers.Span.read(t)
        if (span != null) t = span.rest
        val weekly = WEEKLY.containsMatchIn(t)
        val daily = DAILY.containsMatchIn(t)
        t = DAILY.replace(WEEKLY.replace(t, " "), " ")
        fun has(r: Regex) = r.containsMatchIn(t)
        fun negated(r: Regex) = r.find(t)?.let { NO_JUST_BEFORE.containsMatchIn(t.substring(0, it.range.first)) } == true
        fun wishes(what: What, vararg said: Regex, way: Int = -1, sure: Boolean = false, alone: Boolean = false): List<Wish> {
            var rest = t
            for (r in said) rest = r.replace(rest, " ")
            return find(rest, apps, sure, alone).map { Wish(what, it, way = way) }
        }
        val way = when { Regex("\\b(up|top|above)\\b").containsMatchIn(t) -> 0; Regex("\\b(between|middle|diagonal|corner)\\b").containsMatchIn(t) -> 1
            Regex("\\b(left|right|side|sideways)\\b").containsMatchIn(t) -> 2; else -> -1 }
        val minutes = span?.let { (it.seconds / 60).coerceIn(0, 7 * 24 * 60) } ?: 0
        return when {
            QUESTION.containsMatchIn(t) -> wishes(What.INFO, INFO)
            has(UNLIMIT) -> wishes(What.NO_LIMIT, UNLIMIT)
            (has(LIMIT) || has(TIMER)) && span == null && has(AWAY) -> wishes(What.NO_LIMIT, LIMIT, TIMER, AWAY)
            negated(LIMIT) -> wishes(What.NO_LIMIT, LIMIT, NOT)
            has(LIMIT) -> wishes(What.LIMIT, LIMIT).flatMap { w ->
                if (minutes >= 1) listOf(w.copy(minutes = minutes, weekly = weekly)) else listOf(30, 60).map { w.copy(minutes = it) }
            }
            // "flick settings" and "joystick speed" are about the flick and the joystick: without a verb the app's whole name has to be there
            has(FLICK) || has(STICK) -> if (way < 0 && has(AWAY)) wishes(What.NO_FLICK, FLICK, STICK, AWAY)
                else if (has(PUTTING) || way >= 0 || has(FLICK) || has(ON_STICK)) wishes(What.FLICK, FLICK, STICK, PUTTING, way = way, sure = !has(PUTTING)).filter { has(PUTTING) || it.app!!.label.lowercase() != "settings" } else emptyList()
            has(UNHIDE) || has(AGAIN) -> wishes(What.SHOW, UNHIDE, AGAIN, BACK, HIDE)
            has(ICON) && (has(ERASE) || has(REMOVE)) -> wishes(What.HIDE, ICON, ERASE, REMOVE, NOT)
            // "delete facebook messages" is about something inside it: only the app itself, with nothing else named
            has(ERASE) && !negated(ERASE) -> wishes(What.UNINSTALL, ERASE, GONE, alone = true)
            negated(HIDE) -> wishes(What.SHOW, HIDE, NOT)
            has(HIDE) || has(ERASE) && has(REMOVE) -> wishes(What.HIDE, HIDE, ERASE, REMOVE, NOT)
            has(ERASE) -> emptyList() // "don't delete it": then nothing
            minutes >= 1 && has(UNBLOCK) -> wishes(What.LIMIT, UNBLOCK).map { it.copy(minutes = minutes, weekly = weekly) }
            has(FOCUS) && Regex("\\blet\\b").containsMatchIn(t) -> wishes(What.NO_FOCUS, FOCUS)
            has(FOCUS) && has(STOP) && !has(BLOCK) && Regex("\\b(when|during|while)\\b").containsMatchIn(t) -> wishes(What.FOCUS, FOCUS, STOP)
            has(UNBLOCK) -> wishes(What.NO_FOCUS, UNBLOCK, FOCUS)
            has(BLOCK) && NOT.containsMatchIn(t.substringBefore(BLOCK.find(t)!!.value)) -> wishes(What.NO_FOCUS, NOT, BLOCK, FOCUS)
            has(STUDY) && (has(BLOCK) || has(STOP)) -> wishes(What.FOCUS, STUDY, BLOCK, STOP)
            has(FOCUS) && has(AWAY) -> wishes(What.NO_FOCUS, FOCUS, AWAY)
            has(BLOCK) -> wishes(What.FOCUS, BLOCK, FOCUS)
            has(FOCUS) && has(PUTTING) -> wishes(What.FOCUS, FOCUS, PUTTING)
            has(UNSTAR) -> wishes(What.UNSTAR, UNSTAR)
            has(STAR) && has(AWAY) -> wishes(What.UNSTAR, STAR, AWAY)
            negated(STAR) -> wishes(What.UNSTAR, STAR, NOT)
            has(STAR) -> wishes(What.STAR, STAR)
            has(REMOVE) && has(GONE) -> wishes(What.UNINSTALL, REMOVE, GONE, alone = true)
            has(REMOVE) -> wishes(What.HIDE, REMOVE, alone = true).take(1).flatMap { listOf(it, it.copy(what = What.UNINSTALL)) }
            Regex("^show ").containsMatchIn(t) -> wishes(What.SHOW, Regex("^show "))
            has(INFO) -> wishes(What.INFO, INFO)
            // "instagram 30 min a day", "only an hour of youtube"
            minutes >= 1 && (!has(NOT_LIMIT) || daily) -> wishes(What.LIMIT, TIMER).take(1).map { it.copy(minutes = minutes, weekly = weekly) }
            else -> emptyList()
        }
    }

    /**
     * The app meant by [said]: by its whole name, the start of it or of a word in it, or a small typo; or its whole name somewhere
     * among other words ("telegram app completely"). [sure]: whole names only. [alone]: no other words that mean something.
     */
    internal fun find(said: String, apps: List<Named>, sure: Boolean = false, alone: Boolean = false): List<Named> {
        val whole = said.replace(Regex("\\s+"), " ").trim()
        val short = whole.split(' ').filter { it !in SMALL }.joinToString(" ")
        for (q in listOf(whole, short).distinct()) {
            if (q.length < 2) continue
            val scored = apps.mapNotNull { a ->
                val l = a.label.lowercase()
                val s = when {
                    l == q -> 0
                    l.startsWith("$q ") -> 1
                    q.length >= 3 && l.startsWith(q) -> 2
                    q.length >= 3 && l.split(' ', '-', '.').any { it.startsWith(q) } -> 3
                    q.length >= 5 && (l.split(' ') + l).any { SettingsMatch.edits(it, q) <= if (q.length >= 8) 2 else 1 } -> 5
                    q.length >= 4 && l.contains(q) -> 4
                    else -> return@mapNotNull null
                }
                a to s
            }
            val best = scored.minOfOrNull { it.second }?.takeIf { !sure || it == 0 } ?: continue
            return scored.filter { it.second == best }.map { it.first }.sortedBy { it.label.length }.take(3)
        }
        return apps.filter { it.label.length >= 4 && " ${it.label.lowercase()} " in " $whole " }.sortedByDescending { it.label.length }.take(1)
            .filter { a -> !alone || " $whole ".replace(" ${a.label.lowercase()} ", " ").trim().split(' ').all { it.isEmpty() || it in SMALL || it in EMPTY_WORDS } }
    }

    private val EMPTY_WORDS = setOf("gone", "now", "already", "fully", "again", "hidden", "icon", "anymore", "any", "more", "dont", "don't", "really", "too", "right", "phone", "stupid", "annoying", "useless", "old", "unused", "pls", "plz",
        "thanks", "thank", "asap", "quick", "quickly", "immediately", "hate", "ok", "okay", "bro", "im", "i'm", "done", "never", "so", "much", "waste", "wasting")
}
