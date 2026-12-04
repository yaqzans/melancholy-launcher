package nickrout.lenslauncher.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Weather on home (docs/mockups/weather.png): now, today's high and low, and the next likely rain today, from
 * Open-Meteo (free, no account). Only a rough location leaves the phone, rounded to about 1 km. Refreshed at most every
 * 30 minutes; the last answer is kept so home never waits on the network. Call [refresh] off the main thread.
 */
object Weather {

    class Now(val temp: Int, val code: Int, val high: Int, val low: Int, val rainAt: String?)

    private const val PREFS = "pollex_weather"
    private const val MAX_AGE = 30 * 60_000L

    @JvmStatic
    fun hasLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** The last answer, or null if there is none yet. Cheap: safe on the main thread. */
    @JvmStatic
    fun cached(context: Context): Now? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("json", null) ?: return null
        return try { parse(JSONObject(raw)) } catch (e: Exception) { null }
    }

    /** Fetch again if the last answer is older than 30 minutes. True when a new answer was stored. */
    @JvmStatic
    fun refresh(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("at", 0L) < MAX_AGE && prefs.contains("json")) return false
        if (!hasLocation(context)) return false
        val loc = lastLocation(context) ?: return false
        val lat = Math.round(loc.latitude * 100) / 100.0 // about 1 km: enough for weather, not an address
        val lon = Math.round(loc.longitude * 100) / 100.0
        val f = java.util.Locale.getDefault().country in setOf("US", "LR", "MM")
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
            "&hourly=precipitation_probability&forecast_days=1&timezone=auto" +
            if (f) "&temperature_unit=fahrenheit" else ""
        val body = try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return false
                c.inputStream.bufferedReader().use { it.readText() }
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            return false
        }
        try { parse(JSONObject(body)) } catch (e: Exception) { return false } // never store an answer we cannot read
        prefs.edit().putString("json", body).putLong("at", System.currentTimeMillis()).apply()
        return true
    }

    private fun lastLocation(context: Context): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: Location? = null
        for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)) {
            val l = try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } ?: continue
            if (best == null || l.time > best.time) best = l
        }
        return best
    }

    @JvmStatic
    fun parse(j: JSONObject): Now {
        val cur = j.getJSONObject("current")
        val daily = j.getJSONObject("daily")
        val hourly = j.optJSONObject("hourly")
        var rainAt: String? = null
        if (hourly != null) {
            val nowHour = cur.getString("time").take(13) // "2026-12-04T08"
            val times = hourly.getJSONArray("time")
            val prob = hourly.getJSONArray("precipitation_probability")
            for (i in 0 until times.length()) {
                val t = times.getString(i)
                if (t.take(13) <= nowHour || prob.isNull(i)) continue
                if (prob.getInt(i) >= 50) {
                    rainAt = t.substring(11, 13).toInt().let { h ->
                        when {
                            h == 0 -> "12 am"; h < 12 -> "$h am"; h == 12 -> "12 pm"; else -> "${h - 12} pm"
                        }
                    }
                    break
                }
            }
        }
        return Now(
            Math.round(cur.getDouble("temperature_2m")).toInt(), cur.getInt("weather_code"),
            Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
            Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(), rainAt,
        )
    }

    /** One word for a WMO weather code. */
    @JvmStatic
    fun word(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> ""
    }

    /** "24° Clear" */
    @JvmStatic
    fun shortText(n: Now): String = "${n.temp}°  ${word(n.code)}".trim()

    /** "24° Clear  ·  29° / 19°  ·  rain at 6 pm" */
    @JvmStatic
    fun longText(n: Now): String {
        val parts = arrayListOf(shortText(n), "${n.high}° / ${n.low}°")
        if (n.rainAt != null) parts.add("rain at ${n.rainAt}")
        return parts.joinToString("  ·  ")
    }
}
