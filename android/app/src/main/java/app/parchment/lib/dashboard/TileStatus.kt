package app.parchment.lib.dashboard

import app.parchment.types.OfflineRegionStatus

/** What a dashboard tile reports about ongoing work, beside its title (`lib/dashboard/tile-status.ts`, 30). */
data class TileStatus(
    val indicator: Indicator,
    val text: Label,
    val error: Boolean = false,
    /** 0–100, for [Indicator.Progress]. */
    val percent: Int? = null,
) {
    enum class Indicator { Progress, Spinner, Live, Dot, None }

    /** [count] picks the plural form. */
    data class Label(val key: String, val count: Int? = null, val params: Map<String, Int> = emptyMap())
}

data class OfflineAreaProgress(
    val status: OfflineRegionStatus,
    val percent: Int,
    /** Parts to save, weighting the area in the overall percent. */
    val total: Int,
    /** Parts that couldn't be saved. */
    val failed: Int,
)

private fun overallPercent(areas: List<OfflineAreaProgress>): Int {
    val total = areas.sumOf { it.total }
    if (total == 0) return areas.sumOf { it.percent } / maxOf(areas.size, 1)
    return (areas.sumOf { it.percent.toLong() * it.total } / total).toInt()
}

/** Saving beats paused beats failed; saved areas at rest show nothing. */
fun offlineMapsStatus(areas: List<OfflineAreaProgress>): TileStatus? {
    val saving = areas.filter { it.status == OfflineRegionStatus.Downloading }
    if (saving.isNotEmpty()) {
        val percent = overallPercent(saving)
        return TileStatus(TileStatus.Indicator.Progress, TileStatus.Label("offlineMaps.region.saving", params = mapOf("percent" to percent)), percent = percent)
    }
    val paused = areas.filter { it.status == OfflineRegionStatus.Paused }
    if (paused.isNotEmpty()) {
        return TileStatus(TileStatus.Indicator.None, TileStatus.Label("offlineMaps.region.paused", params = mapOf("percent" to overallPercent(paused))))
    }
    val failed = areas.filter { it.status == OfflineRegionStatus.Failed }.sumOf { it.failed }
    if (failed > 0) return TileStatus(TileStatus.Indicator.None, TileStatus.Label("dashboard.status.notSaved", count = failed), error = true)
    return null
}

/** How the last question ended while Ask wasn't open. */
enum class AskUnseen { Done, Error }

fun askStatus(running: Boolean, unseen: AskUnseen?): TileStatus? = when {
    running -> TileStatus(TileStatus.Indicator.Spinner, TileStatus.Label("dashboard.status.thinking"))
    unseen == AskUnseen.Done -> TileStatus(TileStatus.Indicator.Dot, TileStatus.Label("dashboard.status.answerReady"))
    unseen == AskUnseen.Error -> TileStatus(TileStatus.Indicator.None, TileStatus.Label("dashboard.status.notAnswered"), error = true)
    else -> null
}

/** Invitations wait on the user, so they win over sharing, which only reports. */
fun lookoutStatus(invitations: Int, sharingWith: Int): TileStatus? = when {
    invitations > 0 -> TileStatus(TileStatus.Indicator.Dot, TileStatus.Label("dashboard.status.invitations", count = invitations))
    sharingWith > 0 -> TileStatus(TileStatus.Indicator.Live, TileStatus.Label("dashboard.status.sharing", count = sharingWith))
    else -> null
}

enum class Recording { Off, Recording, Paused }

fun timelineStatus(recording: Recording): TileStatus? = when (recording) {
    Recording.Recording -> TileStatus(TileStatus.Indicator.Live, TileStatus.Label("locationRecording.status.recording"))
    Recording.Paused -> TileStatus(TileStatus.Indicator.None, TileStatus.Label("locationRecording.pausedIndefinitely"))
    Recording.Off -> null
}

/** The library tiles with offline writes, by the queue's mutation type prefix. */
enum class LibraryQueueTile(val mutationPrefix: String) { Collections("bookmark"), Routes("route"), Canvases("canvas") }

data class QueuedChange(val type: String, val failed: Boolean)

fun libraryStatus(queue: List<QueuedChange>, tile: LibraryQueueTile): TileStatus? {
    val mine = queue.filter { it.type.startsWith(tile.mutationPrefix + ":") }
    if (mine.any { it.failed }) return TileStatus(TileStatus.Indicator.None, TileStatus.Label("offline.sync.failed"), error = true)
    if (mine.isEmpty()) return null
    return TileStatus(TileStatus.Indicator.None, TileStatus.Label("dashboard.status.pending", count = mine.size))
}
