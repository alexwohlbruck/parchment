package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransitStageTextTest {
    private val keyed = Translate { key, args, _ ->
        val last = key.substringAfterLast('.')
        if (args.isEmpty()) last else "$last ${args.values.joinToString(",")}"
    }

    private fun riding(stopsLeft: Int = 4, alighting: Boolean = false) =
        TransitStage.Riding(1, stopsLeft, 2, "Halsey St", "Tillary St", null, 1200.0, alighting)

    @Test fun `counts down to a departure`() {
        assertEquals("departsIn 4m", stageHeadline(TransitStage.Wait(1, "Halsey St", 240_000.0), 0.0, keyed))
    }

    @Test fun `says departing now in the last half minute`() {
        assertEquals("departingNow", stageHeadline(TransitStage.Wait(1, "Halsey St", 20_000.0), 0.0, keyed))
    }

    @Test fun `names the stop to get off at`() = assertEquals("getOffAt Tillary St", stageHeadline(riding(), 0.0, keyed))

    @Test fun `warns one stop out`() = assertEquals("getOffNext", stageHeadline(riding(stopsLeft = 1), 0.0, keyed))

    @Test fun `says to get off at the stop`() = assertEquals("getOffNow", stageHeadline(riding(alighting = true), 0.0, keyed))

    @Test fun `leaves a missed stop to the full card`() = assertNull(stageHeadline(TransitStage.MissedStop(1, "Tillary St"), 0.0, keyed))
}
