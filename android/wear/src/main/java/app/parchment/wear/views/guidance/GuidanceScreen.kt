package app.parchment.wear.views.guidance

import app.parchment.wear.components.RoundTextInset
import app.parchment.wear.components.outdoors.climbText
import app.parchment.wear.components.outdoors.ElevationProfile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.VerticalPageIndicator
import androidx.wear.compose.material3.VerticalPagerScaffold
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.foundation.pager.VerticalPager
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchHandoff
import app.parchment.wear.components.modeIcon
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.components.t
import app.parchment.wear.components.transformedItem
import app.parchment.wear.R
import app.parchment.wear.components.LaneRow
import app.parchment.wear.components.LocalAmbient
import androidx.compose.foundation.layout.wrapContentHeight
import app.parchment.wear.components.LineBullet
import app.parchment.wear.components.ManeuverGlyph
import app.parchment.wear.components.maneuverKindOf
import app.parchment.wear.stores.WatchStore
import androidx.compose.material.icons.automirrored.filled.List
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.ui.draw.rotate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.units.formatDistance
import app.parchment.wear.components.ListText
import app.parchment.wear.lib.guidance.BackToRoute
import app.parchment.wear.stores.guidance.WatchGuidanceSession

private const val TICK_MS = 5_000L

/** Each side of the square inscribed in a round screen, so centred text never meets the bezel. */
private const val ROUND_INSET = 0.146f

/**
 * 31c: guidance on vertical pages, the turn, the trip and the map, from the watch's own session (31k) or the phone's
 * mirror. Page 1 sits on the scheme's primary container (exception E6).
 */
@Composable
fun GuidanceScreen(
    received: WatchStore.Received?,
    local: WatchGuidanceSession.Local?,
    model: GuidanceViewModel,
    route: List<List<Double>>,
    map: @Composable (route: List<List<Double>>, travelMode: String) -> Unit,
    hasSteps: Boolean,
    headings: () -> Flow<Float?>,
    metric: Boolean,
    openSteps: () -> Unit,
    openVoice: () -> Unit,
    arrival: ArrivalRow,
    done: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TICK_MS)
            now = System.currentTimeMillis()
        }
    }
    val state = local?.state ?: received?.state
    if (state == null) {
        LaunchedEffect(Unit) { done() }
        return
    }
    val pager = rememberPagerState(pageCount = { 3 })
    val away = local == null && isPhoneAway(received, now)
    if (LocalAmbient.current?.ambient == true) return TurnPage(state, away, now, local, headings, metric, ambient = true)
    val onGo = if (local != null) model::settleHandoff else null
    VerticalPagerScaffold(pagerState = pager, pageIndicator = { VerticalPageIndicator(pager, Modifier.clipToBounds()) }) {
        VerticalPager(state = pager) { page ->
            AnimatedPage(page, pager) {
                when (page) {
                    0 -> if (state.arrived) ArrivedPage(done) else TurnPage(state, away, now, local, headings, metric, onGo = onGo)
                    1 -> TripPage(state, local, model, hasSteps, openSteps, openVoice, metric, arrival)
                    else -> map(route, state.mode)
                }
            }
        }
    }
}

/** The turn, tinted (E6); dimmed, the same words in the content colour on black, with no bar to keep lit. */
@Composable
private fun TurnPage(
    state: WatchGuidanceState, away: Boolean, nowMs: Long, local: WatchGuidanceSession.Local?, headings: () -> Flow<Float?>, metric: Boolean,
    ambient: Boolean = false,
    onGo: (() -> Unit)? = null,
) {
    ScreenScaffold(
        if (ambient) Modifier else Modifier.background(MaterialTheme.colorScheme.primaryContainer),
        timeText = { TimeText(backgroundColor = Color.Transparent) },
    ) { padding ->
        CompositionLocalProvider(LocalContentColor provides if (ambient) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer) {
            val inset = Modifier.fillMaxSize().padding(padding).padding(horizontal = (LocalConfiguration.current.screenWidthDp * ROUND_INSET).dp)
            val back = local?.backToRoute
            val handoff = state.handoff
            if (state.arrived) Text(stringResource(R.string.guidance__banner__arrived), inset.wrapContentHeight(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            else if (back != null && !state.rerouting) BackToRouteContent(back, headings, metric, inset)
            else if (handoff != null) HandoffContent(handoff, inset, onGo.takeIf { !ambient })
            else TurnContent(state, away, nowMs, local?.scheduled == true, inset, showProgress = !ambient)
        }
    }
}

/** Off route with no connection (31k): an arrow at the route (exception E9), turned by the compass, and how far it is. */
@Composable
private fun BackToRouteContent(back: BackToRoute, headings: () -> Flow<Float?>, metric: Boolean, modifier: Modifier) {
    val heading by remember(headings) { headings() }.collectAsStateWithLifecycle(null)
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(48.dp).rotate((back.bearingDeg - (heading ?: 0f)).toFloat()))
        Text(formatDistance(back.distanceMeters, metric), style = MaterialTheme.typography.displayMedium, maxLines = 1)
        Text(
            stringResource(R.string.watch__guidance__backToRoute),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** A change of mode (14e's handoff card): the next mode's icon, the card's words, and Go while the watch guides. */
@Composable
private fun HandoffContent(handoff: WatchHandoff, modifier: Modifier, onGo: (() -> Unit)?) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        TravelMode.of(handoff.nextMode)?.let { Icon(modeIcon(it), contentDescription = null, modifier = Modifier.size(40.dp)) }
        Text(
            handoff.text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        onGo?.let { CompactButton(onClick = it, modifier = Modifier.padding(top = 4.dp), label = { Text(stringResource(R.string.guidance__handoff__go)) }) }
    }
}

@Composable
private fun TurnContent(state: WatchGuidanceState, away: Boolean, nowMs: Long, scheduled: Boolean, modifier: Modifier, showProgress: Boolean = true) {
    Column(
        modifier.alpha(if (away) 0.5f else 1f),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val transit = state.transit
        if (transit != null) {
            transit.line?.let { LineBullet(it.name, it.colour, it.textColour) }
            val at = transit.departureAt
            if (at == null) {
                Text(state.headline, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                val minutes = ((at - nowMs) / 60_000).coerceAtLeast(0)
                Text(
                    formatDurationLong(minutes * 60.0, stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes)),
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.semantics {
                        contentDescription = state.headline
                        liveRegion = LiveRegionMode.Polite
                    },
                )
                if (scheduled) Text(stringResource(R.string.platform__departure__scheduled), style = MaterialTheme.typography.labelMedium)
            }
            state.road?.let { Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else {
            val kind = maneuverKindOf(state.maneuverIcon)
            kind?.let { ManeuverGlyph(it, null, Modifier.size(48.dp), exit = state.exit) }
            state.distanceText?.let { Text(it, style = MaterialTheme.typography.displayMedium, maxLines = 1) }
            if (kind != null && !state.lanes.isNullOrEmpty()) LaneRow(state.lanes.orEmpty(), kind)
            Text(
                if (state.rerouting) stringResource(R.string.guidance__banner__rerouting) else state.road ?: state.headline,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (state.nextHeadline != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.guidance__banner__then), style = MaterialTheme.typography.labelSmall)
                    maneuverKindOf(state.nextManeuverIcon)?.let { ManeuverGlyph(it, null, Modifier.size(16.dp)) }
                    Text(state.nextHeadline.orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        state.progress?.takeIf { showProgress }?.let { progress ->
            val onTint = MaterialTheme.colorScheme.onPrimaryContainer
            val fraction by rememberUpdatedState(progress / 100f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ProgressIndicatorDefaults.colors(indicatorColor = onTint, trackColor = onTint.copy(alpha = 0.24f)),
            )
        }
        if (away) Text(stringResource(R.string.watch__guidance__phoneAway), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TripPage(
    state: WatchGuidanceState, local: WatchGuidanceSession.Local?, model: GuidanceViewModel, hasSteps: Boolean, openSteps: () -> Unit,
    openVoice: () -> Unit, metric: Boolean, arrival: ArrivalRow,
) {
    val list = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            state.arrivalTime?.let { arrival ->
                item { Text(arrival, Modifier.transformedItem(this, spec), style = MaterialTheme.typography.titleLarge) }
            }
            state.remainingText?.let { remaining ->
                item { Text(remaining, Modifier.transformedItem(this, spec), style = MaterialTheme.typography.bodyMedium) }
            }
            state.destinationName?.let { name ->
                item { Text(name, Modifier.transformedItem(this, spec), style = MaterialTheme.typography.bodySmall, maxLines = 2, textAlign = TextAlign.Center) }
            }
            when {
                arrival.sharingWith != null -> {
                    item { ListText(t(R.string.watch__guidance__sharingArrival, "names" to arrival.sharingWith), spec) }
                    if (arrival.queued) item { ListText(stringResource(R.string.watch__guidance__arrivalQueued), spec, small = true) }
                }
                arrival.canShare -> item {
                    Button(
                        onClick = arrival.open,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(Icons.Filled.Group, contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(R.string.watch__guidance__shareArrival)) },
                    )
                }
            }
            local?.profile?.let { profile ->
                item { ElevationProfile(profile, metric, Modifier.transformedItem(this, spec).padding(horizontal = RoundTextInset), position = local.along) }
                item {
                    val top = profile.toTop(local.along)
                    ListText(top?.let { t(R.string.watch__route__toTop, "distance" to formatDistance(it, metric)) } ?: climbText(profile, metric), spec, small = true)
                }
            }
            local?.takeIf { it.tookOver }?.let {
                item { ListText(stringResource(R.string.watch__guidance__tookOver), spec) }
            }
            local?.takeIf { it.lowBattery }?.let {
                item { ListText(stringResource(R.string.watch__guidance__lowBattery), spec) }
            }
            local?.let { session ->
                item {
                    Button(
                        onClick = openVoice,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(voiceIcon(session.voice), contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(voiceLabel(session.voice))) },
                    )
                }
            }
            item {
                Button(
                    onClick = { model.setMuted(!state.muted) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    icon = { Icon(if (state.muted) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, contentDescription = null) },
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(if (state.muted) R.string.guidance__background__unmute else R.string.guidance__background__mute)) },
                )
            }
            if (hasSteps) {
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
            item {
                Button(
                    onClick = model::end,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    icon = { Icon(Icons.Filled.Close, contentDescription = null) },
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(R.string.guidance__exitShort)) },
                )
            }
        }
    }
}

@Composable
private fun ArrivedPage(done: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = list, edgeButton = { EdgeButton(onClick = done) { Text(stringResource(R.string.general__done)) } }) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item { ManeuverGlyph(app.parchment.lib.directions.ManeuverKind.Arrive, null, Modifier.size(48.dp).transformedHeight(this, spec)) }
            item {
                Text(
                    stringResource(R.string.guidance__banner__arrived),
                    Modifier.fillMaxWidth().transformedItem(this, spec),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
