package app.parchment.wear.stores.guidance

import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.watch.WatchCue
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import java.io.IOException

class FakeGuideDevice : GuideDevice {
    var onFix: ((Fix) -> Unit)? = null
    val intervals = mutableListOf<Long>()
    val taps = mutableListOf<WatchCue>()
    val spoken = mutableListOf<String>()
    var reroutes = 0
    val rerouteModes = mutableListOf<String>()
    var offline = false
    /** What a reroute answers from where the watch is to the segment's end; none by default. */
    var fresh: ((Coordinates, Coordinates, String) -> List<NavSegmentInput>?)? = null

    override fun startLocation(intervalMs: Long, settle: Boolean, onFix: (Fix) -> Unit) {
        intervals += intervalMs
        this.onFix = onFix
    }

    override fun stopLocation() {
        onFix = null
    }

    override fun speak(text: String) {
        spoken += text
    }

    override fun stopSpeech() = Unit

    override fun tap(cue: WatchCue) {
        taps += cue
    }

    override suspend fun reroute(from: Coordinates, heading: Double?, to: Coordinates, mode: String): List<NavSegmentInput>? {
        reroutes++
        rerouteModes += mode
        if (offline) throw IOException("offline")
        return fresh?.invoke(from, to, mode)
    }

    var departures: List<NearbyDeparture> = emptyList()
    val departureAsks = mutableListOf<Coordinates>()

    override suspend fun departures(at: Coordinates, fromMs: Double): List<NearbyDeparture> {
        departureAsks += at
        if (offline) throw IOException("offline")
        return departures
    }
}
