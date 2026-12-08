package app.parchment.lib.locationhistory

import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val start = Instant.ofEpochSecond(1_800_000_000)

private fun fix(seconds: Double, north: Double = 0.0, accuracy: Double = 8.0, course: Double? = null) =
    RecordingFix(start.plusMillis((seconds * 1000).toLong()), 35.0 + north / 111_195, -80.0, accuracy, course = course)

/** 18d · *Points kept while moving*. */
class ThinningTest {
    private val walking = RecordingActivity.Walking

    @Test
    fun `keeps the first accurate fix and drops inaccurate ones`() {
        assertTrue(Thinning.keep(fix(0.0), null, walking, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(0.0, accuracy = 60.0), null, walking, RecordingMode.Routes))
        assertTrue(Thinning.keep(fix(0.0, accuracy = 150.0), null, walking, RecordingMode.Places))
        assertFalse(Thinning.keep(fix(0.0, accuracy = -1.0), null, walking, RecordingMode.Routes))
    }

    @Test
    fun `needs distance and time by activity`() {
        val last = fix(0.0)
        assertTrue(Thinning.keep(fix(5.0, 16.0), last, walking, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(4.0, 16.0), last, walking, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(5.0, 14.0), last, walking, RecordingMode.Routes))
        assertTrue(Thinning.keep(fix(4.0, 26.0), last, RecordingActivity.Cycling, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(3.0, 40.0), last, RecordingActivity.Driving, RecordingMode.Routes))
        assertTrue(Thinning.keep(fix(3.0, 51.0), last, RecordingActivity.Driving, RecordingMode.Routes))
    }

    @Test
    fun `keeps a turn and a minute's wait`() {
        assertTrue(Thinning.keep(fix(1.0, 6.0, course = 120.0), fix(0.0, course = 80.0), RecordingActivity.Driving, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(1.0, 6.0, course = 100.0), fix(0.0, course = 80.0), RecordingActivity.Driving, RecordingMode.Routes))
        assertTrue(Thinning.keep(fix(61.0, 9.0), fix(0.0), walking, RecordingMode.Routes))
        assertFalse(Thinning.keep(fix(61.0, 7.0), fix(0.0), walking, RecordingMode.Routes))
    }

    @Test
    fun `drops older fixes`() {
        assertFalse(Thinning.keep(fix(0.0, 100.0), fix(10.0), walking, RecordingMode.Routes))
    }
}

/** 18d · *Stays*, without motion. */
class StayDetectorTest {
    @Test
    fun `five minutes within 100 metres is a stay and leaving 150 ends it`() {
        val detector = StayDetector()
        assertNull(detector.add(fix(0.0, 500.0)))
        val events = (0..10).mapNotNull { i -> detector.add(fix(60 + i * 30.0, (i % 3) * 20.0)) }
        val arrived = events.first() as StayDetector.Event.Arrived
        assertEquals(start.plusSeconds(60), arrived.at)
        assertTrue(detector.isStaying)
        assertNull(detector.add(fix(500.0, 100.0)))
        val departed = detector.add(fix(560.0, 300.0)) as StayDetector.Event.Departed
        assertEquals(start.plusSeconds(560), departed.at)
    }
}

/** 18d · *What a point looks like*. */
class OverlandFeatureTest {
    @Test
    fun `encodes the fields Dawarich keeps and leaves out unknowns`() {
        val point = RecordingFix(Instant.ofEpochMilli(1_796_652_191_400), 35.227_094, -80.843_128, 8.0, 221.0, 4.0, 1.4, 270.0)
        val feature = OverlandFeature.encode(point, RecordingActivity.Walking, RecordingBattery(RecordingBattery.State.Unplugged, 0.82), OverlandFeature.deviceId("3F9A1C2E-1111-2222"))
        assertEquals(JsonArray(listOf(JsonPrimitive(-80.84313), JsonPrimitive(35.22709))), feature["geometry"]!!.jsonObject["coordinates"])
        val p = feature["properties"]!!.jsonObject
        assertEquals("2026-12-07T14:03:11Z", p["timestamp"]!!.jsonPrimitive.content)
        assertEquals(JsonArray(listOf(JsonPrimitive("walking"))), p["motion"])
        assertEquals("unplugged", p["battery_state"]!!.jsonPrimitive.content)
        assertEquals(0.82, p["battery_level"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals("parchment-android-3f9a1c2e", p["device_id"]!!.jsonPrimitive.content)
        assertEquals(
            setOf("timestamp", "horizontal_accuracy", "altitude", "vertical_accuracy", "speed", "course", "motion", "battery_state", "battery_level", "device_id"),
            p.keys,
        )
        val bare = OverlandFeature.encode(point.copy(speed = -1.0, course = null, altitude = null), RecordingActivity.Unknown, null, "d")["properties"] as JsonObject
        assertEquals(setOf("timestamp", "horizontal_accuracy", "vertical_accuracy", "device_id"), bare.keys)
    }
}

/** 18d · *Batches* and the upload result table. */
class RecordingUploadTest {
    @Test
    fun `reads Dawarich's answers`() {
        assertEquals(
            listOf(RecordingUpload.Outcome.Saved, RecordingUpload.Outcome.Refused, RecordingUpload.Outcome.Split, RecordingUpload.Outcome.Retry,
                RecordingUpload.Outcome.Retry, RecordingUpload.Outcome.Retry, RecordingUpload.Outcome.Failed, RecordingUpload.Outcome.Failed),
            listOf(201, 401, 422, 429, 500, 503, 400, 404).map(RecordingUpload::outcome),
        )
    }

    @Test
    fun `batches at one hundred points or a fifteen-minute-old point`() {
        val now = start.plusSeconds(3600)
        assertFalse(RecordingUpload.isDue(0, null, now))
        assertTrue(RecordingUpload.isDue(100, now, now))
        assertFalse(RecordingUpload.isDue(99, now.minusSeconds(60), now))
        assertTrue(RecordingUpload.isDue(1, now.minusSeconds(15 * 60), now))
    }

    @Test
    fun `a refused batch splits in halves down to the bad point`() {
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), RecordingUpload.halves(listOf(1, 2, 3, 4, 5)))
        assertEquals(listOf(listOf(1), listOf(2)), RecordingUpload.halves(listOf(1, 2)))
        assertTrue(RecordingUpload.halves(listOf(1)).isEmpty())
    }
}

/** 18d · *The steps*, for each starting state. */
class BackgroundLocationStepsTest {
    private val ready = BackgroundLocationState(Ask.Granted, precise = true, background = Ask.Granted, disclosureShown = true, motion = Ask.Granted, notifications = Ask.Granted)
    private fun next(state: BackgroundLocationState, tried: Set<BackgroundStep> = emptySet(), reason: BackgroundReason = BackgroundReason.Recording) =
        BackgroundLocationSteps.next(state, tried, reason)

    @Test
    fun `runs only the undecided steps, the disclosure right before the background request`() {
        val fresh = BackgroundLocationState(Ask.Askable, false, Ask.Askable, false, Ask.Askable, Ask.Askable)
        assertEquals(BackgroundStep.Foreground, next(fresh))
        val whileUsing = fresh.copy(foreground = Ask.Granted, precise = true)
        assertEquals(BackgroundStep.Disclosure, next(whileUsing))
        assertEquals(BackgroundStep.Background, next(whileUsing, setOf(BackgroundStep.Disclosure)))
        assertEquals(BackgroundStep.Background, next(whileUsing.copy(disclosureShown = true)))
        val always = whileUsing.copy(background = Ask.Granted)
        assertEquals(BackgroundStep.Motion, next(always))
        assertEquals(BackgroundStep.Notifications, next(always, reason = BackgroundReason.Sharing))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.Granted), next(ready))
    }

    @Test
    fun `refusals finish with what's missing`() {
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.Denied), next(ready.copy(foreground = Ask.Refused)))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.Denied), next(ready.copy(foreground = Ask.Askable), setOf(BackgroundStep.Foreground)))
        assertEquals(BackgroundStep.Precise, next(ready.copy(precise = false)))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.NeedsPrecise), next(ready.copy(precise = false), setOf(BackgroundStep.Precise)))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.Granted), next(ready.copy(precise = false), reason = BackgroundReason.Sharing))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.NeedsAlways), next(ready.copy(background = Ask.Refused)))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.NeedsAlways), next(ready.copy(background = Ask.Askable), setOf(BackgroundStep.Background)))
        assertEquals(BackgroundStep.Finish(BackgroundOutcome.Granted), next(ready.copy(motion = Ask.Refused, notifications = Ask.Refused)))
    }
}
