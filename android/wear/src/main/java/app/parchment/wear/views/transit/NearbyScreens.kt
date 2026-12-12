package app.parchment.wear.views.transit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.DirectionsTransit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.WatchStop
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.friendAgo
import app.parchment.lib.widgets.friendAwaySeconds
import app.parchment.wear.components.transformedItem
import app.parchment.wear.R
import app.parchment.wear.components.CenteredItems
import app.parchment.wear.components.Header
import app.parchment.wear.components.TopItems
import app.parchment.wear.components.LineBullet
import app.parchment.wear.components.ListText
import app.parchment.wear.components.t
import app.parchment.wear.components.headerPadding
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.lib.transit.runsText
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

/** Recomposes on the minute, so countdowns tick without a request (31d acceptance 2). */
@Composable
fun rememberMinuteClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - now % 60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** Refreshes [model] now and every 30 s while the screen is in front, never in the background. */
@Composable
fun RefreshWhileVisible(model: NearbyViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                model.refresh()
                delay(NearbyViewModel.REFRESH_MS)
            }
        }
    }
}

/** Nearby departures (31d): the nearest stations' lines with their next runs, then the saved stops. */
@Composable
fun NearbyScreen(model: NearbyViewModel, savedStops: List<WatchStop>, openLine: (NearbyStation, NearbyLine) -> Unit, openStop: (WatchStop) -> Unit) {
    RefreshWhileVisible(model)
    val ui by model.ui.collectAsStateWithLifecycle()
    val now = rememberMinuteClock()
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val short = ui.loading || (ui.stations.isEmpty() && savedStops.isEmpty())
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = if (short) CenteredItems else TopItems) {
            when {
                ui.loading -> item { CircularProgressIndicator(Modifier.size(32.dp).transformedHeight(this, spec)) }
                ui.stations.isEmpty() && ui.located -> item { ListText(stringResource(R.string.platform__widget__nearby__none), spec) }
                ui.stations.isEmpty() && savedStops.isEmpty() -> item { ListText(stringResource(R.string.platform__widget__nearby__none), spec) }
            }
            stations(ui, now, spec, openLine)
            if (savedStops.isNotEmpty()) {
                item { Header(stringResource(R.string.watch__nearby__savedStops), spec) }
                savedStops.forEach { stop ->
                    item {
                        Button(
                            onClick = { openStop(stop) },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            icon = { Icon(Icons.Outlined.DirectionsTransit, contentDescription = null) },
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            transformation = SurfaceTransformation(spec),
                            label = { Text(stop.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        }
    }
}

/** One saved stop's own departures. */
@Composable
fun StopScreen(model: NearbyViewModel, openLine: (NearbyStation, NearbyLine) -> Unit) {
    RefreshWhileVisible(model)
    val ui by model.ui.collectAsStateWithLifecycle()
    val now = rememberMinuteClock()
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = if (ui.loading || ui.stations.isEmpty()) CenteredItems else TopItems) {
            when {
                ui.loading -> item { CircularProgressIndicator(Modifier.size(32.dp).transformedHeight(this, spec)) }
                ui.stations.isEmpty() -> item { ListText(stringResource(R.string.place__transit__noUpcomingDepartures), spec) }
            }
            stations(ui, now, spec, openLine)
        }
    }
}

private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope.stations(
    ui: NearbyUi,
    now: Long,
    spec: TransformationSpec,
    openLine: (NearbyStation, NearbyLine) -> Unit,
) {
    ui.stations.forEach { station ->
        item { StationHeader(station, spec) }
        station.lines.forEach { line ->
            item { LineButton(line, now, spec) { openLine(station, line) } }
        }
    }
    if (ui.offline || (ui.fetchedAtMs != null && now - ui.fetchedAtMs > STALE_MS)) {
        ui.fetchedAtMs?.let { at -> item { AgeCaption(at, now, spec) } }
    }
}

private const val STALE_MS = 2 * 60_000L

@Composable
private fun TransformingLazyColumnItemScope.AgeCaption(atMs: Long, now: Long, spec: TransformationSpec) {
    val context = LocalContext.current
    val ago = remember(atMs, now) { friendAgo(atMs, now, context.translate()) }
    ListText(t(R.string.place__transit__updatedAgo, "ago" to ago), spec, small = true)
}

@Composable
private fun TransformingLazyColumnItemScope.StationHeader(station: NearbyStation, spec: TransformationSpec) {
    val walk = formatDurationLong(friendAwaySeconds(station.distance), stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes))
    ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(station.name, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t(R.string.platform__widget__wantToGo__walk, "duration" to walk), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A line and direction: bullet, headsign, and its next two runs, live ones in the accent with the live glyph. */
@Composable
private fun TransformingLazyColumnItemScope.LineButton(line: NearbyLine, now: Long, spec: TransformationSpec, onClick: () -> Unit) {
    val context = LocalContext.current
    val runs = remember(line.departuresMs, now) { runsText(line.departuresMs.take(2), now, context.translate()) }
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { LineBullet(line.bullet.label, line.bullet.color, line.bullet.textColor) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = { RunsLabel(runs, line.realtime, line.alert) },
        label = { Text(line.headsign, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun RunsLabel(runs: String, realtime: Boolean, alert: Boolean) {
    val live = stringResource(R.string.place__transit__realTimeData)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (alert) Icon(Icons.Filled.Warning, stringResource(R.string.place__transit__alerts__title), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
        if (realtime) Icon(Icons.Filled.RssFeed, live, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
        Text(runs, color = if (realtime) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A line's next runs at a station; each one counts down on the watch face when tapped. */
@Composable
fun LineScreen(selected: SelectedLine?, alert: String?, countDown: (NearbyStation, NearbyLine, Long) -> Unit) {
    val (station, line) = selected ?: return
    val now = rememberMinuteClock()
    val context = LocalContext.current
    var confirmed by remember { mutableStateOf(false) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().headerPadding(this).transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        LineBullet(line.bullet.label, line.bullet.color, line.bullet.textColor)
                        Text(line.headsign, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item { ListText(station.name, spec, small = true) }
            alert?.let { header ->
                item {
                    Row(Modifier.fillMaxWidth().transformedItem(this, spec).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                        Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        Text(header, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            line.departuresMs.filter { it > now }.forEach { at ->
                item {
                    val clock = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
                    val minutes = runsText(listOf(at), now, context.translate())
                    Button(
                        onClick = { countDown(station, line, at); confirmed = true },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        secondaryLabel = { Text(stringResource(R.string.watch__departure__countDown)) },
                        label = { Text("$clock · $minutes", maxLines = 1) },
                    )
                }
            }
        }
    }
    SuccessConfirmationDialog(visible = confirmed, onDismissRequest = { confirmed = false }, curvedText = null)
}
