package app.parchment.services.guidance

import app.parchment.lib.guidance.DockAlternative
import app.parchment.lib.guidance.DockNeed
import app.parchment.types.Coordinates
import kotlinx.coroutines.CancellationException

// Debug builds only: live stations rarely fill on cue, so `--es dock-scenario fill` empties the watched one.

private val FILLING_COUNTS = listOf(6, 4, 2, 0)
private const val SWITCHED_COUNT = 8
private const val SCENARIO_POLL_MS = 5_000L

/** The first station watched runs out over four checks, 5 s apart; any switched to keeps room. Alternatives stay live. */
class FillingDockSource(private val live: DockSource) : DockSource {
    private var filling: Coordinates? = null
    private var checks = 0

    override suspend fun station(location: Coordinates): StationStatus {
        val real = try {
            live.station(location)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (filling == null) filling = location
        val n = if (location == filling) FILLING_COUNTS[minOf(checks++, FILLING_COUNTS.lastIndex)] else SWITCHED_COUNT
        return StationStatus(real?.stationId ?: "scenario-${location.lat},${location.lng}", real?.name.orEmpty(), bikes = n, docks = n)
    }

    override suspend fun alternatives(location: Coordinates, need: DockNeed, target: Coordinates?): List<DockAlternative> =
        live.alternatives(location, need, target)

    override fun pollInterval(defaultMs: Long): Long = SCENARIO_POLL_MS
}
