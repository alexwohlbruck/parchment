package app.parchment.components.dashboard

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.dashboard.LibraryQueueTile
import app.parchment.lib.dashboard.OfflineAreaProgress
import app.parchment.lib.dashboard.QueuedChange
import app.parchment.lib.dashboard.Recording
import app.parchment.lib.dashboard.TileStatus
import app.parchment.lib.dashboard.askStatus
import app.parchment.lib.dashboard.libraryStatus
import app.parchment.lib.dashboard.lookoutStatus
import app.parchment.lib.dashboard.offlineMapsStatus
import app.parchment.lib.dashboard.timelineStatus
import app.parchment.lib.i18n.t
import app.parchment.router.LibraryKind
import app.parchment.router.Route
import app.parchment.services.sync.MutationStatus
import app.parchment.stores.friends.LocationSharingStore
import app.parchment.stores.locationhistory.RecordingStatus

/** Each tile's ongoing work, from the stores that already track it (30). */
class TileStatuses(
    private val offlineMaps: TileStatus?,
    private val ask: TileStatus?,
    private val lookout: TileStatus?,
    private val timeline: TileStatus?,
    private val library: (LibraryQueueTile) -> TileStatus?,
    /** A question still running, or answered while Ask was closed, reopens its conversation. */
    val askRoute: Route.Ask,
) {
    fun of(route: Route): TileStatus? = when (route) {
        is Route.Library -> when (route.tab) {
            LibraryKind.Collections -> library(LibraryQueueTile.Collections)
            LibraryKind.Routes -> library(LibraryQueueTile.Routes)
            LibraryKind.Canvases -> library(LibraryQueueTile.Canvases)
            else -> null
        }
        is Route.Ask -> ask
        Route.Lookout -> lookout
        is Route.Timeline -> timeline
        Route.OfflineMaps -> offlineMaps
        else -> null
    }
}

@Composable
fun rememberTileStatuses(): TileStatuses {
    val container = LocalAppContainer.current
    container.tileStatusFixture?.let { return remember(it) { tileStatusFixture(it) } }
    val offline = container.offlineStore
    val areas by remember(offline) { offline.regions }.collectAsStateWithLifecycle(emptyList())
    val percents by offline.percents.collectAsStateWithLifecycle()
    val ask by container.askStore.state.collectAsStateWithLifecycle()
    val invitations by container.friendsStore.invitations.collectAsStateWithLifecycle()
    val shares by container.locationSharingStore.configs.collectAsStateWithLifecycle()
    val now by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val recorder = container.locationRecordingStore
    val recordingSettings by recorder.settings.collectAsStateWithLifecycle()
    val recordingPermission by recorder.permission.collectAsStateWithLifecycle()
    val savingBattery by recorder.savingBattery.collectAsStateWithLifecycle()
    val queue by container.syncStore.counts.collectAsStateWithLifecycle()

    val offlineStatus = remember(areas, percents) {
        offlineMapsStatus(areas.map { OfflineAreaProgress(it.status, offline.percent(it), it.total, it.failed) })
    }
    val recording = remember(recordingSettings, recordingPermission, savingBattery) {
        when (recorder.status()) {
            RecordingStatus.Recording, RecordingStatus.SavingBattery, is RecordingStatus.Saved -> Recording.Recording
            is RecordingStatus.Paused -> Recording.Paused
            else -> Recording.Off
        }
    }
    val changes = remember(queue) { (queue.pending + queue.failed).map { QueuedChange(it.type, it.status == MutationStatus.Failed) } }
    val threadId = ask.threadId
    return TileStatuses(
        offlineMaps = offlineStatus,
        ask = askStatus(ask.isRunning, ask.unseen),
        lookout = lookoutStatus(invitations.count { it.isIncoming }, shares.count { LocationSharingStore.isActive(it, now) }),
        timeline = timelineStatus(recording),
        library = { libraryStatus(changes, it) },
        askRoute = if ((ask.isRunning || ask.unseen != null) && threadId != null) Route.Ask(thread = threadId) else Route.Ask(),
    )
}

@Composable
fun tileStatusText(status: TileStatus): String = t(status.text.key, status.text.params, status.text.count)

/** A mark on the tile's icon corner: a spinner, a pulse for live work, a dot for something new. */
@Composable
fun TileStatusBadge(status: TileStatus, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.surfaceContainerHigh
    val primary = MaterialTheme.colorScheme.primary
    when (status.indicator) {
        TileStatus.Indicator.Spinner -> Box(modifier.size(18.dp).background(ring, CircleShape), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        }
        TileStatus.Indicator.Live -> LiveDot(modifier)
        TileStatus.Indicator.Dot -> Box(modifier.size(14.dp).background(ring, CircleShape).padding(2.dp).background(primary, CircleShape))
        TileStatus.Indicator.Progress, TileStatus.Indicator.None -> Unit
    }
}

/** Progress along the tile's bottom edge, in M3 Expressive's wavy style. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TileProgressBar(status: TileStatus, modifier: Modifier = Modifier) {
    val stroke = with(LocalDensity.current) { Stroke(3.dp.toPx(), cap = StrokeCap.Round) }
    LinearWavyProgressIndicator(
        progress = { (status.percent ?: 0) / 100f },
        modifier = modifier.fillMaxWidth().height(6.dp),
        stroke = stroke,
        trackStroke = stroke,
        wavelength = 16.dp,
    )
}

@Composable
private fun LiveDot(modifier: Modifier) {
    val ring = MaterialTheme.colorScheme.surfaceContainerHigh
    val primary = MaterialTheme.colorScheme.primary
    val still = rememberReduceMotion()
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "pulse",
    )
    Box(modifier.size(14.dp), contentAlignment = Alignment.Center) {
        if (!still) Box(Modifier.size(10.dp).scale(pulse).alpha((2f - pulse) * 0.5f).background(primary, CircleShape))
        Box(Modifier.size(14.dp).background(ring, CircleShape).padding(2.dp).background(primary, CircleShape))
    }
}
