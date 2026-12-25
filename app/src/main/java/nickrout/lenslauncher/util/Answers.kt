package nickrout.lenslauncher.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * What the app list's search can answer by itself: sums, a few units, a timer, an alarm. Fixed rules, nothing leaves the phone.
 * Pure, so all of it is tested on the PC.
 */
object Answers {

    sealed class Answer {
        /** "12 × 7 = 84"; [value] is what a tap copies. */
        data class Sum(val words: String, val value: String) : Answer()
        data class Timer(val seconds: Int) : Answer()
        /** [hour] 0 to 23. */
        data class Alarm(val hour: Int, val minute: Int) : Answer()
    }

    /** [nowMinute] = minutes after midnight, to choose between 6 in the morning and 6 in the evening. */
    @JvmStatic
    fun read(query: String, nowMinute: Int): Answer? {
        val q = plain(query)
        if (q.none { it.isDigit() } && Span.read(q) == null) return null
        return alarm(q, nowMinute) ?: timer(q) ?: units(q) ?: sum(q)
    }

    /** Small letters, one space, digits of any script as 0 to 9. */
    internal fun plain(s: String): String = buildString {
        for (c in s.trim().lowercase()) append(if (c.isDigit()) Character.getNumericValue(c).toString() else c.toString())
    }.replace(Regex("\\s+"), " ")

    // ---- a length of time in words

    class Span(val seconds: Int, /** What was said besides it. */ val rest: String) {
        companion object {
            private val COUNT = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0, "seven" to 7.0,
                "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "forty five" to 45.0,
                "fifty" to 50.0, "sixty" to 60.0, "ninety" to 90.0, "half an" to 0.5, "half" to 0.5, "a couple of" to 2.0)
            private val ONE = Regex("(?<![\\w.])(\\d+(?:[.,]\\d+)?|${COUNT.keys.sortedByDescending { it.length }.joinToString("|")}) ?(hours?|hrs?|h|minutes?|mins?|min|m|seconds?|secs?|s)( and a half)?(?!\\w)")

            fun read(text: String): Span? {
                val t = Regex("(\\w+) and (?:a )?half (?=h|m)").replace(text) { m -> (m.groupValues[1].toDoubleOrNull() ?: COUNT[m.groupValues[1]])?.let { "${it + 0.5} " } ?: m.value }.replace(Regex("(\\d+) ?h ?(\\d{1,2})(?!\\w)"), "$1h $2min").replace(Regex("(\\d)(h|hr|hrs)(\\d)"), "$1$2 $3")
                val all = ONE.findAll(t).toList()
                if (all.isEmpty()) return null
                var sum = 0.0
                for (m in all) {
                    val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: COUNT[m.groupValues[1]] ?: continue
                    val unit = when (m.groupValues[2][0]) { 'h' -> 3600; 's' -> 1; else -> 60 }
                    sum += (n + if (m.groupValues[3].isNotEmpty()) 0.5 else 0.0) * unit
                }
                if (sum < 1 || sum > 7 * 86_400) return null
                return Span(Math.round(sum).toInt(), ONE.replace(t, " ").replace(Regex("\\s+"), " ").trim())
            }
        }
    }

    // ---- timer and alarm

    private val TIMER = Regex("\\b(tim+er|tiemr|countdown|count down|remind me|egg timer)\\b")

    private fun timer(q: String): Answer.Timer? {
        if (!TIMER.containsMatchIn(q)) return null
        val bare = Regex("^(?:set |start )?(?:a |an )?(?:tim+er|countdown)(?: for| of)? (\\d{1,3})$|^(\\d{1,3}) (?:tim+er|countdown)$").find(q)
        // "timer 10" is ten minutes, "timer 90" ninety seconds; the row says which before you tap it
        if (bare != null) return (bare.groupValues[1] + bare.groupValues[2]).toInt().takeIf { it > 0 }?.let { Answer.Timer(if (it > 60) it else it * 60) }
        val s = Span.read(q) ?: return null
        return if (s.seconds <= 86_400 && s.rest.split(' ').size <= 7) Answer.Timer(s.seconds) else null
    }

    private val ALARM = Regex("^(?:(?:set |make |add |put )?(?:an? |my |the )?alarm(?: clock)?|wake me(?: up)?)(?: at| for| to| on)? (\\d{1,2})(?:[:. ]?(\\d{2}))? ?(am|pm|a\\.m\\.?|p\\.m\\.?|in the morning|in the evening|at night|o'?clock)?(?: (?:for|to) .{2,40})?$")
    private val ALARM_AFTER = Regex("^(\\d{1,2})(?:[:. ]?(\\d{2}))? ?(am|pm|a\\.m\\.?|p\\.m\\.?)? alarm$")

    private fun alarm(q: String, nowMinute: Int): Answer.Alarm? {
        val m = ALARM.find(q) ?: ALARM_AFTER.find(q) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val part = m.groupValues[3]
        if (h > 23 || min > 59) return null
        when {
            part.startsWith("a") && !part.startsWith("at") || part.endsWith("morning") -> { if (h > 12) return null; h %= 12 }
            part.startsWith("p") || part.endsWith("evening") || part == "at night" -> { if (h > 12) return null; h = h % 12 + 12 }
            h in 1..12 -> {
                val early = h % 12 * 60 + min; val late = early + 720
                h = if (q.startsWith("wake")) h % 12 // nobody asks to be woken in the evening
                    else if ((early - nowMinute).mod(1440).let { if (it == 0) 1440 else it } <= (late - nowMinute).mod(1440).let { if (it == 0) 1440 else it }) h % 12 else h % 12 + 12
            }
        }
        return Answer.Alarm(h, min)
    }

    // ---- units

    private class U(val kind: Int, val names: String, val shown: String, val by: Double)
    private val UNITS = listOf(U(0, "km|kilometers?|kilometres?|kms", "km", 1000.0), U(0, "mi|miles?", "miles", 1609.344), U(0, "m|meters?|metres?", "m", 1.0),
        U(0, "ft|feet|foot", "feet", 0.3048), U(0, "cm|centimeters?|centimetres?", "cm", 0.01), U(0, "in|inch|inches", "inches", 0.0254),
        U(1, "kg|kgs|kilos?|kilograms?", "kg", 1.0), U(1, "lbs?|pounds?", "lb", 0.45359237), U(1, "g|grams?", "g", 0.001), U(1, "oz|ounces?", "oz", 0.028349523),
        U(2, "°? ?c|celsius|centigrade", "°C", 0.0), U(2, "°? ?f|fahrenheit", "°F", 0.0))
    private val CONVERT = Regex("^(?:how (?:much|many|far) is )?(-?\\d[\\d,]*(?:\\.\\d+)?) ?([a-z° ]+?) (?:in|to|into|as|=) ?(?:a |an )?([a-z° ]+)$")

    private fun units(q: String): Answer.Sum? {
        val m = CONVERT.find(q) ?: return null
        fun unit(s: String) = UNITS.firstOrNull { Regex("^(${it.names})$").matches(s.trim()) }
        val from = unit(m.groupValues[2]) ?: return null
        val to = unit(m.groupValues[3]) ?: return null
        if (from.kind != to.kind || from === to) return null
        val x = commas(m.groupValues[1]).toDoubleOrNull() ?: return null
        val y = when {
            from.kind != 2 -> x * from.by / to.by
            from.shown == "°C" -> x * 9 / 5 + 32
            else -> (x - 32) * 5 / 9
        }
        val v = shown(Math.round(y * 100) / 100.0)
        return Answer.Sum("${shown(x)} ${from.shown} = $v ${to.shown}", v)
    }

    // ---- sums

    private val WORDED = listOf(Regex("^divide (.+) by (.+)$") to "$1/$2", Regex("^multiply (.+) (?:by|with|and) (.+)$") to "$1*$2", Regex("^add (.+) (?:and|to) (.+)$") to "$1+$2", Regex("\\bdivided by\\b|\\bover\\b|÷") to "/", Regex("\\bmultiplied by\\b|\\btimes\\b|×") to "*", Regex("(?<=[\\d)% ])x(?=[\\d( ])") to "*", Regex("\\bplus\\b") to "+",
        Regex("\\bminus\\b|−") to "-", Regex("\\bpercent\\b|\\bper cent\\b") to "%", Regex("% ?of\\b") to "%*", Regex("^(what is|what's|whats|how much is|calculate|calc) ") to "", Regex("\\?|=$") to "")

    internal fun sum(query: String): Answer.Sum? {
        var s = query
        for ((r, to) in WORDED) s = r.replace(s, to)
        val said = s.replace(" ", "")
        s = commas(said)
        if (s.length > 60 || !Regex("[\\d.+\\-*/^%()]+").matches(s)) return null
        if (Regex("(?<![\\d.])0\\d").containsMatchIn(s)) return null // a phone number, not a sum
        if (Regex("^\\d{5,}-\\d+$").matches(said) || Regex("^\\d{1,4}([-/])\\d{1,2}\\1\\d{1,4}$").matches(s)) return null // a number to call, a date
        val p = Parser(s)
        val v = try { p.all() } catch (e: IllegalArgumentException) { return null }
        if (p.did == 0 || v.isNaN() || v.isInfinite() || abs(v) >= 1e15) return null
        val pretty = s.replace("%*", "% of ").replace("*", " × ").replace("/", " ÷ ").replace("+", " + ").replace(Regex("(?<=[\\d)%])-"), " − ")
        return Answer.Sum("$pretty = ${shown(v)}", shown(v))
    }

    // 1,200 and 1,00,000 are grouped; in 2,5 and 12,50 and 0,125 the comma is a decimal point
    private fun commas(s: String): String = Regex("(?<![\\d.,])[1-9]\\d{0,2}(?:,\\d{2,3})*,\\d{3}(?![\\d,])").replace(s) { it.value.replace(",", "") }
        .replace(Regex("(?<![\\d.,])0,(?=\\d+(?![\\d,]))"), "0.")
        .replace(Regex("(?<=\\d),(?=\\d{1,2}(?!\\d))"), ".")

    private fun shown(v: Double): String {
        val r = java.math.BigDecimal(v).round(java.math.MathContext(12)).let { if (it.scale() > 8) it.setScale(8, java.math.RoundingMode.HALF_UP) else it }
        return if (r.signum() == 0) "0" else r.stripTrailingZeros().toPlainString()
    }

    // plus and minus, then times and divided by, then powers; a percent after plus or minus is a percent of what is before it
    private class Parser(private val s: String) {
        private var i = 0
        var did = 0
        private var percent = false // the last value read was a bare percent
        private fun fail(): Nothing = throw IllegalArgumentException()
        fun all(): Double = add().also { if (i != s.length) fail() }
        private fun next(c: Char) = (i < s.length && s[i] == c).also { if (it) i++ }
        private fun add(): Double {
            var v = times()
            while (true) {
                val sign = if (next('+')) 1 else if (next('-')) -1 else return v
                did++
                val r = times()
                v += sign * if (percent) v * r else r
                percent = false
            }
        }
        private fun times(): Double {
            var v = power()
            while (true) {
                if (next('*')) { did++; v *= power(); percent = false } else if (next('/')) { did++; v /= power(); percent = false } else return v
            }
        }
        private fun power(): Double {
            val v = value()
            if (!next('^')) return v
            did++
            return v.pow(power()).also { percent = false }
        }
        private fun value(): Double {
            percent = false
            if (next('-')) return -value()
            var v: Double
            if (next('(')) { v = add(); if (!next(')')) fail(); percent = false }
            else {
                val from = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                v = s.substring(from, i).toDoubleOrNull() ?: fail()
            }
            if (next('%')) { v /= 100; percent = true; did++ }
            return v
        }
    }

    /** "10 min", "1 h 30 min", "45 s". */
    @JvmStatic
    fun spanText(seconds: Int): String {
        val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
        return listOfNotNull(if (h > 0) "$h h" else null, if (m > 0) "$m min" else null, if (s > 0) "$s s" else null).joinToString(" ")
    }

    /** "6:30 am". */
    @JvmStatic
    fun clockText(hour: Int, minute: Int): String = String.format(Locale.US, "%d:%02d %s", (hour + 11) % 12 + 1, minute, if (hour < 12) "am" else "pm")
}
