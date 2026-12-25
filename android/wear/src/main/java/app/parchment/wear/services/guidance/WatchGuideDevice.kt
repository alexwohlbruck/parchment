package app.parchment.wear.services.guidance

import app.parchment.lib.api.ApiException
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.watch.WatchCue
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import app.parchment.wear.services.directions.WatchDirectionsService
import app.parchment.wear.services.transit.WatchTransitService
import app.parchment.wear.services.location.GuidanceLocation
import app.parchment.wear.stores.guidance.GuideDevice
import java.io.IOException

/** The session's inputs and outputs on a Wear OS watch. */
class WatchGuideDevice(
    private val location: GuidanceLocation,
    private val speech: WatchSpeech,
    private val haptics: HapticPlayer,
    private val directions: WatchDirectionsService,
    private val transit: WatchTransitService,
    private val hapticsOn: () -> Boolean,
) : GuideDevice {
    private var lastSpeed: Double? = null

    override fun startLocation(intervalMs: Long, settle: Boolean, onFix: (Fix) -> Unit) = location.start(intervalMs, settle) { fix ->
        lastSpeed = fix.speed
        onFix(fix)
    }

    override fun stopLocation() = location.stop()

    override fun speak(text: String) = speech.speak(text)

    override fun stopSpeech() = speech.stop()

    override fun tap(cue: WatchCue) {
        if (hapticsOn()) haptics.tap(cue)
    }

    /** One retry on a dropped connection; a server's refusal is no route, not no connection. */
    override suspend fun reroute(from: Coordinates, heading: Double?, to: Coordinates, mode: String): List<NavSegmentInput>? = try {
        try {
            directions.reroute(from, heading, lastSpeed, to, mode)
        } catch (e: ApiException) {
            throw e
        } catch (_: IOException) {
            directions.reroute(from, heading, lastSpeed, to, mode)
        }
    } catch (_: ApiException) {
        null
    }

    override suspend fun departures(at: Coordinates, fromMs: Double): List<NearbyDeparture> = transit.departures(at, fromMs)
}
