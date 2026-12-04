package nickrout.lenslauncher.util

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherTest {

    // the shape Open-Meteo answers with (checked against a live reply on 2026-12-04)
    private fun reply(probs: String) = JSONObject(
        """{"current":{"time":"2026-12-04T14:15","temperature_2m":23.6,"weather_code":2},
           "daily":{"temperature_2m_max":[29.4],"temperature_2m_min":[18.5]},
           "hourly":{"time":["2026-12-04T13:00","2026-12-04T14:00","2026-12-04T15:00","2026-12-04T18:00","2026-12-04T23:00"],
                     "precipitation_probability":$probs}}"""
    )

    @Test
    fun readsNowHighLowAndNextRain() {
        val n = Weather.parse(reply("[90,90,10,60,80]"))
        assertEquals(24, n.temp)
        assertEquals(29, n.high)
        assertEquals(19, n.low)
        assertEquals("6 pm", n.rainAt) // the hours before and at now are skipped
        assertEquals("24°  Partly cloudy  ·  29° / 19°  ·  rain at 6 pm", Weather.longText(n))
    }

    @Test
    fun noRainWhenEveryLaterHourIsBelowHalf() {
        assertNull(Weather.parse(reply("[90,90,10,40,null]")).rainAt)
    }
}
