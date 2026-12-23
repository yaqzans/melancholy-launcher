package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UpdatesTest {

    @Test
    fun numbersAreComparedAsNumbers() {
        for ((a, b) in listOf("3.2.4" to "3.2.3", "3.2.10" to "3.2.9", "3.3" to "3.2.9", "4.0.0" to "3.9.9", "3.2.3.1" to "3.2.3")) {
            assertTrue("$a > $b", Updates.newer(a, b)); assertFalse("$b < $a", Updates.newer(b, a))
        }
        assertFalse(Updates.newer("3.2.3", "3.2.3")); assertFalse(Updates.newer("3.2", "3.2.0"))
        assertFalse("nothing sure, nothing said", Updates.newer("beta", "3.2.3") || Updates.newer("3.2.4", ""))
    }

    @Test
    fun onlyAPlainReleaseNumberIsTaken() {
        assertEquals("3.2.5", Updates.version("{\"tag_name\":\"v3.2.5\",\"draft\":false,\"prerelease\":false}"))
        for (bad in listOf("", "not json", "[]", "{}", "{\"tag_name\":null}", "{\"tag_name\":\"v3.2.5-beta\"}", "{\"tag_name\":\"Click here http://x\"}",
            "{\"tag_name\":\"v3.2.5\",\"prerelease\":true}", "{\"message\":\"API rate limit exceeded\"}", "{\"tag_name\":\"99999999999.1\"}")) assertNull(bad, Updates.version(bad))
    }

    @Test
    fun atMostOnceADay() {
        val h = 3_600_000L; val now = 1_800_000_000_000L
        assertTrue("never asked", Updates.due(now, 0L, 0L))
        assertFalse("answered an hour ago", Updates.due(now, now - h, now - h))
        assertTrue("a day ago", Updates.due(now, now - 25 * h, now - 25 * h))
        assertFalse("no answer an hour ago", Updates.due(now, now - 25 * h, now - h))
        assertTrue("no answer 7 hours ago", Updates.due(now, now - 25 * h, now - 7 * h))
        assertTrue("the clock was set back", Updates.due(now, now + 900 * h, now + 900 * h))
    }
}
