package app.parchment.wear.views.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.units.formatDistance
import app.parchment.wear.R
import app.parchment.lib.watch.WatchSnapshotKeys
import app.parchment.lib.watch.WatchSnapshotRequest
import app.parchment.lib.watch.thinLine
import app.parchment.wear.components.LineBullet
import app.parchment.wear.components.ListText
import app.parchment.wear.components.MapSnapshot
import app.parchment.wear.components.RequestSnapshot
import app.parchment.wear.components.snapshotSize
import app.parchment.wear.stores.ImageStore
import app.parchment.wear.components.ManeuverGlyph
import app.parchment.wear.components.modeIcon
import app.parchment.wear.components.t
import app.parchment.wear.lib.directions.RouteStep
import app.parchment.wear.lib.directions.TravelMode
import java.text.DateFormat
import java.time.Duration
import java.time.Instant
import java.util.Date
import kotlinx.coroutines.launch

private fun clock(instant: Instant): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date.from(instant))

/** The route overview (31b): how long, how, and Start, which hands guidance to the phone. */
@Composable
fun RouteOverviewScreen(
    model: RouteViewModel,
    phoneInReach: Boolean,
    images: ImageStore,
    requestSnapshot: (WatchSnapshotRequest) -> Unit,
    openSteps: () -> Unit,
    started: () -> Unit,
) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val (width, height, round) = snapshotSize()
    val snapshotKey = WatchSnapshotKeys.route(model.place.id, ui.mode.id)
    RequestSnapshot(ui.plan?.takeIf { phoneInReach && it.geometry.size > 1 }?.let { WatchSnapshotRequest(snapshotKey, width, height, round, route = thinLine(it.geometry)) }, requestSnapshot)
    val scope = rememberCoroutineScope()
    var needsPhone by remember { mutableStateOf(false) }
    val canStart = phoneInReach && ui.plan != null && !needsPhone
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = {
            EdgeButton(
                onClick = {
                    scope.launch {
                        when (model.start()) {
                            StartOutcome.Started -> started()
                            StartOutcome.NeedsPhone -> needsPhone = true
                            StartOutcome.Failed -> Unit
                        }
                    }
                },
                enabled = canStart,
                buttonSize = if (phoneInReach) EdgeButtonSize.Medium else EdgeButtonSize.Large,
            ) {
                Text(stringResource(if (phoneInReach) R.string.guidance__start else R.string.watch__route__startOnPhone), textAlign = TextAlign.Center)
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                Text(
                    model.place.name,
                    Modifier.fillMaxWidth().transformedHeight(this, spec),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            model.place.collection?.let { collection ->
                item { ListText(collection, spec) }
            }
            item { ModePicker(ui.mode, model::select, Modifier.transformedHeight(this, spec)) }
            val plan = ui.plan
            when {
                ui.loading -> item { CircularProgressIndicator(Modifier.size(32.dp).transformedHeight(this, spec)) }
                ui.error == RouteError.Offline -> item { ListText(stringResource(R.string.watch__offline__times), spec) }
                ui.error != null || plan == null -> item { ListText(stringResource(R.string.directions__noRoutes), spec) }
                else -> {
                    item {
                        Text(
                            formatDurationLong(plan.durationSeconds, stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes)),
                            Modifier.fillMaxWidth().transformedHeight(this, spec),
                            style = MaterialTheme.typography.displaySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                    plan.arriveAt?.let { at -> item { ListText(t(R.string.guidance__background__eta, "time" to clock(at)), spec) } }
                    plan.firstRide?.let { ride ->
                        item {
                            Card(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                                FlowRow(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    plan.lines.forEach { LineBullet(it.name, it.colour, it.textColour) }
                                }
                                Text(
                                    t(R.string.guidance__recovery__fromAt, "stop" to ride.stop.orEmpty(), "time" to clock(ride.departAt)),
                                    Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                )
                                plan.leaveBy?.let { leave ->
                                    val minutes = Duration.between(Instant.now(), leave).toMinutes()
                                    if (minutes in 1..60) {
                                        val duration = formatDurationLong(minutes * 60.0, stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes))
                                        Text(
                                            t(R.string.platform__widget__leaveBy__leaveIn, "duration" to duration),
                                            Modifier.fillMaxWidth(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item { MapSnapshot(images, snapshotKey, null, Modifier.transformedHeight(this, spec)) }
                    item {
                        Button(
                            onClick = openSteps,
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            transformation = SurfaceTransformation(spec),
                            label = { Text(stringResource(R.string.guidance__menu__steps)) },
                        )
                    }
                }
            }
            if (needsPhone) item { ListText(stringResource(R.string.watch__guidance__needsPhone), spec) }
        }
    }
}

/** Four icon toggles in a stock button group, the selected mode checked; TalkBack reads each mode's name. */
@Composable
private fun ModePicker(selected: TravelMode, select: (TravelMode) -> Unit, modifier: Modifier = Modifier) {
    ButtonGroup(modifier.fillMaxWidth()) {
        TravelMode.entries.forEach { mode ->
            val label = t(mode.labelKey)
            IconToggleButton(
                checked = mode == selected,
                onCheckedChange = { select(mode) },
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
            ) {
                Icon(modeIcon(mode), contentDescription = null)
            }
        }
    }
}

/** A route's maneuvers: glyph, instruction and the distance to the next; the overview's plan or the phone's guided route. */
@Composable
fun StepsScreen(steps: List<RouteStep>, metric: Boolean) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.guidance__menu__steps))
                }
            }
            items(steps.size) { index ->
                val step = steps[index]
                Card(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    ManeuverGlyph(step.kind, contentDescription = null, Modifier.size(24.dp).align(Alignment.CenterHorizontally))
                    Text(step.text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    step.distanceMeters?.takeIf { it > 0 }?.let {
                        Text(
                            formatDistance(it, metric),
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
