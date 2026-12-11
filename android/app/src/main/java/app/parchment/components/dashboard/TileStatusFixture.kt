package app.parchment.components.dashboard

import app.parchment.lib.dashboard.AskUnseen
import app.parchment.lib.dashboard.LibraryQueueTile
import app.parchment.lib.dashboard.OfflineAreaProgress
import app.parchment.lib.dashboard.QueuedChange
import app.parchment.lib.dashboard.Recording
import app.parchment.lib.dashboard.askStatus
import app.parchment.lib.dashboard.libraryStatus
import app.parchment.lib.dashboard.lookoutStatus
import app.parchment.lib.dashboard.offlineMapsStatus
import app.parchment.lib.dashboard.timelineStatus
import app.parchment.router.Route
import app.parchment.types.OfflineRegionStatus

/** `--es tile-status-fixture <scenario>`: every tile's status from one scenario, through the real model (30). */
internal fun tileStatusFixture(scenario: String): TileStatuses {
    val failed = scenario == "failed"
    val settled = scenario == "settled"
    val area = when {
        failed -> OfflineRegionStatus.Failed
        settled -> OfflineRegionStatus.Paused
        else -> OfflineRegionStatus.Downloading
    }
    val queue = listOf(QueuedChange("bookmark:create", false), QueuedChange("bookmark:update", false), QueuedChange("canvas:update", failed))
    return TileStatuses(
        offlineMaps = offlineMapsStatus(listOf(OfflineAreaProgress(area, 47, 1000, if (failed) 2 else 0))),
        ask = askStatus(scenario == "busy", if (failed) AskUnseen.Error else if (settled) AskUnseen.Done else null),
        lookout = if (failed) null else lookoutStatus(if (settled) 2 else 0, 3),
        timeline = timelineStatus(if (failed) Recording.Off else if (settled) Recording.Paused else Recording.Recording),
        library = { tile -> if (tile == LibraryQueueTile.Routes) null else libraryStatus(queue, tile) },
        askRoute = Route.Ask(),
    )
}
