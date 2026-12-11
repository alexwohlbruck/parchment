package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Test

class AheadDisplayTest {
    private val t = Translate { key, args, _ ->
        when (key) {
            "guidance.ahead.ahead" -> "${args["distance"]} ahead"
            "guidance.ahead.detour" -> "+${args["duration"]}"
            "guidance.ahead.onTheWay" -> "On the way"
            else -> key.substringAfterLast('.')
        }
    }

    @Test
    fun `reads how far ahead and the detour`() {
        assertEquals("350 m ahead · +2m", aheadDetail(348.0, 130.0, metric = true, t))
    }

    @Test
    fun `a detour under a minute is on the way`() {
        assertEquals("1.2 km ahead · On the way", aheadDetail(1200.0, 40.0, metric = true, t))
    }

    @Test
    fun `leaves the detour out when it couldn't be routed`() {
        assertEquals("0.5 mi ahead", aheadDetail(800.0, null, metric = false, t))
    }
}
