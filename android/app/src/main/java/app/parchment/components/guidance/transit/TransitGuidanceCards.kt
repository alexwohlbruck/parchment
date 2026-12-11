package app.parchment.components.guidance.transit

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.rememberNowMs
import app.parchment.components.guidance.AlternativeOfferCard
import app.parchment.components.guidance.AlternativeRoutes
import app.parchment.components.guidance.OfferCard
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.lineSequence
import app.parchment.lib.guidance.secondsToStop
import app.parchment.lib.guidance.walksToStop
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.preferences.runPaceFactor
import app.parchment.lib.time.formatDurationCompact
import app.parchment.router.LocalAppNavigator
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.TransitGuidanceState
import kotlinx.coroutines.launch

private const val ITINERARY_OFFER_SECONDS = 12

/** Whether transit leads the top of guidance in the turn banner's place: aboard, waiting, past the plan, or in a station. */
fun transitLeads(state: GuidanceState, transit: TransitGuidanceState): Boolean {
    if (state.status == GuidanceStatus.Arrived) return false
    val stage = state.transit
    return (stage != null && stage !is TransitStage.ToStop) || transit.stationGuide != null
}

/**
 * The web's `InstructionCard` transit paths in the banner's place: the station step, the stage card (compact under a
 * station step), the other runs while waiting, and the recovery after a missed run.
 */
@Composable
fun TransitLead(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val store = container.guidanceStore
    val state by store.state.collectAsStateWithLifecycle()
    val transit by store.transit.state.collectAsStateWithLifecycle()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = units == UnitSystem.Metric
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val nowMs = rememberNowMs(1_000)
    val scope = rememberCoroutineScope()
    var noLaterRun by remember { mutableStateOf(false) }
    val stage = state.transit?.takeIf { it !is TransitStage.ToStop }
    LaunchedEffect(stage?.let { it::class }) { noLaterRun = false }
    val anotherWay = { findAnotherWay(container, navigator) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        transit.stationGuide?.let { StationStepCard(it, nowMs, metric, store.transit::nextStationStep) }
        if (stage != null) TransitStageCard(
            stage = stage,
            segments = state.segments,
            transit = transit,
            nowMs = nowMs,
            use24Hour = use24Hour,
            metric = metric,
            actions = StageActions(
                onPickRun = { store.transit.pickRuns(!transit.runs.open) },
                onNextRun = { scope.launch { noLaterRun = !store.transit.catchNextRun() } },
                onAnotherWay = anotherWay,
                onAlight = { store.transit.alight(stage.segmentIndex) },
            ),
            compact = transit.stationGuide != null,
            noLaterRun = noLaterRun,
        )
        AnimatedVisibility(stage is TransitStage.Wait && transit.runs.open, enter = expandVertically(), exit = shrinkVertically()) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
                RunPicker(transit.runs, nowMs, use24Hour, store.transit::chooseRun, Modifier.padding(vertical = 4.dp))
            }
        }
        transit.recovery?.let { MissedRecoveryCard(it, nowMs, use24Hour, store.transit::takeRecovery, anotherWay) }
    }
}

/** Walking to the stop: the departure, the race and the other runs, under the turn banner. */
@Composable
fun TransitApproachPanel(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val store = container.guidanceStore
    val state by store.state.collectAsStateWithLifecycle()
    val transit by store.transit.state.collectAsStateWithLifecycle()
    val routing by container.navigationPreferencesStore.routing.collectAsStateWithLifecycle()
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val nowMs = rememberNowMs(1_000)
    val stage = state.transit as? TransitStage.ToStop ?: return
    val route = state.route ?: return
    val s = state.progress?.puck?.s ?: 0.0
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitApproach(
            stage = stage,
            segment = state.segments.getOrNull(stage.segmentIndex),
            runs = transit.runs,
            nowMs = nowMs,
            toStopSec = secondsToStop(route, stage, s),
            onFoot = walksToStop(route, stage.segmentIndex),
            runPace = runPaceFactor(routing),
            use24Hour = use24Hour,
            onToggle = { store.transit.pickRuns(!transit.runs.open) },
            onChoose = store.transit::chooseRun,
        )
        transit.recovery?.let { MissedRecoveryCard(it, nowMs, use24Hour, store.transit::takeRecovery, { findAnotherWay(container, navigator) }) }
    }
}

/**
 * The notices transit adds, each straight into the caller's column so none leaves a gap: which vehicle you're on, and a
 * clearly earlier plan in place of a faster-route offer.
 */
@Composable
fun TransitOffers(alternatives: AlternativeRoutes) {
    val store = LocalAppContainer.current.guidanceStore
    val transit by store.transit.state.collectAsStateWithLifecycle()
    val t = rememberTranslate()
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    transit.question?.let { VehicleQuestionCard(it, use24Hour, store.transit::answer) }
    val itinerary = transit.itinerary
    val offer = alternatives.offer
    when {
        itinerary != null -> OfferCard(
            key = itinerary,
            headline = t("guidance.itinerary.sooner", mapOf("duration" to formatDurationCompact(itinerary.gainMs / 1000))),
            detail = itinerary.lines.takeIf { it.isNotEmpty() }?.let { t("guidance.itinerary.take", mapOf("lines" to lineSequence(it, t))) },
            seconds = ITINERARY_OFFER_SECONDS,
            onAccept = store.transit::acceptItinerary,
            onDismiss = store.transit::dismissItinerary,
        )
        offer != null -> AlternativeOfferCard(offer, onAccept = alternatives::accept, onDismiss = alternatives::dismiss)
    }
}
