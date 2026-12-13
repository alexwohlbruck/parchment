package app.parchment.views.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.bookmarks.rememberOpenSavedPlace
import app.parchment.components.timeline.DailyDistanceChart
import app.parchment.components.timeline.TimelineDayHeader
import app.parchment.components.timeline.TimelineMessage
import app.parchment.components.timeline.TimelinePresets
import app.parchment.components.timeline.TimelineRangeBar
import app.parchment.components.timeline.TimelineSegmentRow
import app.parchment.components.timeline.TimelineStopRow
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.timeline.TimelineTotals
import app.parchment.components.ui.t
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.integrations.DawarichConfig
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.timeline.TimelineDays
import app.parchment.lib.timeline.TimelineGate
import app.parchment.lib.timeline.TimelineRanges
import app.parchment.lib.timeline.TimelineStopTarget
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.integrations.IntegrationsStore
import app.parchment.stores.timeline.TimelineFailure
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.LocationHistoryStop
import app.parchment.types.PermissionId

private const val FIT_MAX_ZOOM = 15.0
private const val STOP_ZOOM = 16.0
private const val FIT_PADDING_DP = 40
private const val FIT_DURATION_MS = 1_000

/** `Timeline.vue`: where the user has been over a range, from their own tracker, drawn on the map behind the sheet. */
@Composable
fun Timeline(route: Route.Timeline) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val density = LocalDensity.current
    val store = container.timelineStore
    val state by store.state.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val settled by container.integrationsStore.settled.collectAsStateWithLifecycle()
    val account by container.accountScope.current.collectAsStateWithLifecycle()
    val recording by container.locationRecordingStore.settings.collectAsStateWithLifecycle()
    val fixture = container.timelineFixture
    val hasAccess = fixture || permissions.isEmpty() || PermissionId.LOCATION_SHARING.id in permissions
    val gate = TimelineGate.of(hasAccess, fixture || settled, fixture || IntegrationsStore.isLocationHistoryActive(records))

    LaunchedEffect(gate, account?.account) {
        if (gate != TimelineGate.Open) return@LaunchedEffect store.clear()
        val day = TimelineRanges.day(route.day)
        if (day != null) store.setRange(day) else store.load()
    }
    DisposableEffect(Unit) { onDispose { store.clear() } }
    DisposableEffect(state.drawing) {
        map.timeline = state.drawing
        onDispose { map.timeline = null }
    }
    LaunchedEffect(state.drawing, map.isStyleLoaded) {
        if (!map.isStyleLoaded) return@LaunchedEffect
        val points = state.drawing?.points?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        val bounds = boundsOfPoints(points) ?: return@LaunchedEffect
        val edge = FIT_PADDING_DP * density.density.toDouble()
        map.fitBounds(bounds, Padding(edge, edge, map.bottomPadding + edge, edge), FIT_MAX_ZOOM, FIT_DURATION_MS)
    }

    val openIntegrations = { navigator.navigate(Route.Integrations(capability = "locationHistory")) }
    val openSavedPlace = rememberOpenSavedPlace(navigator)
    val openStop = { stop: LocationHistoryStop ->
        when (val target = TimelineStopTarget.of(stop) { id -> container.bookmarksStore.bookmarks.value.firstOrNull { it.id == id } }) {
            is TimelineStopTarget.SavedPlace -> openSavedPlace(target.bookmark)
            is TimelineStopTarget.Point -> map.flyTo(target.coordinate, STOP_ZOOM)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        SheetHeader(t("timeline.title")) {
            if (gate == TimelineGate.Open && !recording.enabled) RecordMenu { navigator.navigate(Route.Behavior(LOCATION_HISTORY_SECTION)) }
        }
        when (gate) {
            TimelineGate.Locked -> UpgradeMessage()
            TimelineGate.Waiting -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            TimelineGate.NoIntegration -> TimelineMessage(
                R.drawable.ic_history,
                t("timeline.noIntegration.title"),
                t("timeline.noIntegration.description"),
                t("timeline.noIntegration.details"),
            ) { Button(onClick = openIntegrations) { Text(t("timeline.noIntegration.configure")) } }
            TimelineGate.Open -> TimelineList(state, onIntegrations = openIntegrations, onStop = openStop)
        }
    }
}

@Composable
private fun TimelineList(
    state: app.parchment.stores.timeline.TimelineState,
    onIntegrations: () -> Unit,
    onStop: (LocationHistoryStop) -> Unit,
) {
    val container = LocalAppContainer.current
    val store = container.timelineStore
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val degraded by container.integrationsStore.degraded.collectAsStateWithLifecycle()
    val translate = rememberTranslate()
    val metric = units == UnitSystem.Metric
    val entries = state.data?.entries.orEmpty()
    val days = remember(entries, state.range) { TimelineDays.group(entries, state.range.start) }
    val single = TimelineRanges.isSingleDay(state.range)
    LazyColumn(Modifier.fillMaxWidth()) {
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                TimelineRangeBar(state.range, onShift = { store.setRange(TimelineRanges.shift(state.range, it)) }, onPickDay = { store.setRange(TimelineRanges.day(it)) })
                TimelinePresets(TimelineRanges.matchingPreset(state.range), onSelect = { store.setRange(TimelineRanges.preset(it)) })
                state.data?.dailyStats?.takeIf { it.isNotEmpty() }?.let { stats ->
                    DailyDistanceChart(stats, state.range, metric, onPick = { store.setRange(TimelineRanges.day(it)) }, modifier = Modifier.padding(top = 4.dp))
                }
                if (entries.isNotEmpty()) TimelineTotals(TimelineDays.summarize(entries), metric)
            }
        }
        when {
            state.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            state.failure == TimelineFailure.NoAccess -> item(key = "upgrade") { UpgradeMessage() }
            state.failure != null -> item(key = "error") {
                TimelineMessage(R.drawable.ic_history, t("timeline.loadFailed")) {
                    if (state.failure == TimelineFailure.TrackerDown || DawarichConfig.INTEGRATION_ID in degraded) {
                        FilledTonalButton(onClick = onIntegrations) { Text(t("timeline.checkIntegration")) }
                    }
                }
            }
            state.data != null && entries.isEmpty() -> item(key = "empty") { TimelineMessage(R.drawable.ic_history, t("timeline.noEvents")) }
            else -> days.forEach { day ->
                if (!single) stickyHeader(key = "day:${day.key}") { TimelineDayHeader(TimelineDays.dayTitle(day.key, translate), day.summary, metric) }
                items(day.entries, key = { "${day.key}:${it.key}" }) { entry ->
                    when (entry) {
                        is LocationHistoryEntry.Stop -> TimelineStopRow(entry.stop, day.key, onClick = { onStop(entry.stop) }, modifier = Modifier.animateItem())
                        is LocationHistoryEntry.Segment -> TimelineSegmentRow(entry.segment, day.key, metric, modifier = Modifier.animateItem())
                    }
                }
            }
        }
        item(key = "end") { Box(Modifier.padding(bottom = 24.dp)) }
    }
}

@Composable
private fun UpgradeMessage() {
    val tier = t("settings.billing.plan.basic")
    TimelineMessage(R.drawable.ic_lock, t("subscription.upgradeBanner.title", mapOf("tier" to tier)), t("subscription.upgradeBanner.description", mapOf("tier" to tier)))
}

/** When a tracker is active and this phone doesn't record yet: Record on this phone, which opens its Settings section. */
@Composable
private fun RecordMenu(onRecord: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(t("locationRecording.timelineEntry")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_location_on), contentDescription = null) },
                onClick = {
                    open = false
                    onRecord()
                },
            )
        }
    }
}

private const val LOCATION_HISTORY_SECTION = "location-history"
