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

    @Test fun `what follows the ride reads as one line, the destination named`() {
        assertEquals("walk 4 minutes toPlace Union Hall", afterRideText(AfterRide.Walk(240.0, "Union Hall"), keyed))
        assertEquals("cycle 30 seconds", afterRideText(AfterRide.Travel("biking", 30.0), keyed))
        assertEquals("arrive", afterRideText(AfterRide.Arrive(), keyed))
        assertNull(afterRideText(AfterRide.Transfer(NextLine("G"), null, null), keyed))
    }

    @Test fun `the race says the minutes to spare, or how late`() {
        assertEquals("spare 3", raceSpareText(app.parchment.lib.directions.Race(0.0, 0.0, 200_000.0, 0.0, null), keyed))
        assertEquals("spareNone", raceSpareText(app.parchment.lib.directions.Race(0.0, 0.0, 30_000.0, 0.0, null), keyed))
        assertEquals("short 2", raceSpareText(app.parchment.lib.directions.Race(0.0, 0.0, -61_000.0, 0.0, null), keyed))
    }

    @Test fun `the notification counts down to the stop, then the stops left`() {
        assertEquals("departsIn 4m" to "Halsey St", stageNotice(TransitStage.ToStop(1, "Halsey St", 240_000.0), "A", 0.0, keyed))
        assertEquals("getOffAt Tillary St" to "stopsLeft 4", stageNotice(riding(), "A", 0.0, keyed))
        assertEquals("getOffNow" to "Tillary St", stageNotice(riding(alighting = true), "A", 0.0, keyed))
        assertEquals("missedVehicle A" to null, stageNotice(TransitStage.MissedVehicle(1, "Halsey St", 0.0), "A", 0.0, keyed))
    }
}

