package app.parchment.components.guidance

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.guidance.ALTERNATIVES_CHECK_INTERVAL_MS
import app.parchment.lib.guidance.AlternativeCandidate
import app.parchment.lib.guidance.AlternativeOffer
import app.parchment.lib.guidance.currentCandidate
import app.parchment.lib.guidance.offerHeadline
import app.parchment.lib.guidance.alternativeCandidate
import app.parchment.lib.guidance.chooseOffer
import app.parchment.lib.guidance.coordinates
import app.parchment.lib.guidance.puckOrigin
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.shouldCheckAlternatives
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.services.guidance.RerouteService
import app.parchment.lib.guidance.canReroute
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.stores.guidance.RouteOfferEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private const val OFFER_SECONDS = 10
private const val DISMISSED_FOR_MS = 10 * 60_000L

/** A faster way to finish segment [segmentIndex], on offer. */
data class RouteOffer(val segmentIndex: Int, val offer: AlternativeOffer<JsonObject>)

/** Every way to finish segment [segmentIndex] the Routes panel lists, and the one already followed. */
data class RouteChoices(val segmentIndex: Int, val candidates: List<AlternativeCandidate<JsonObject>>, val current: AlternativeCandidate<JsonObject>?, val remaining: Double)

@Stable
class AlternativeRoutes internal constructor(
    private val store: GuidanceStore,
    private val canvas: MapCanvasState,
    private val service: RerouteService,
    private val scope: CoroutineScope,
) {
    var offer by mutableStateOf<RouteOffer?>(null)
        private set
    internal var dismissedUntil = 0L

    var choices by mutableStateOf<RouteChoices?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    private var fetching: Job? = null

    internal fun show(next: RouteOffer?) {
        offer = next
        preview(next?.offer?.route)
        store.publishOffer(next?.let { RouteOfferEvent(it.offer.reason, it.offer.saved, it.offer.via, ::accept, ::dismiss) })
    }

    /** Draws [route] faded beside the one followed, or clears it with null. */
    fun preview(route: JsonObject?) {
        canvas.alternativeLine = (route?.get("geometry") as? JsonArray)?.let(::coordinates)
    }

    /** Asks for every way to finish the segment now, for the Routes panel. */
    fun fetchChoices() {
        fetching?.cancel()
        choices = null
        loading = true
        fetching = scope.launch {
            try {
                choices = candidates(store, service, gated = false)
            } finally {
                loading = false
            }
        }
    }

    fun closeChoices() {
        fetching?.cancel()
        choices = null
        preview(offer?.offer?.route)
    }

    fun takeChoice(candidate: AlternativeCandidate<JsonObject>) {
        val list = choices ?: return
        closeChoices()
        if (candidate !== list.current) {
            show(null)
            store.takeAlternative(list.segmentIndex, candidate.route)
        }
    }

    fun dismiss() {
        dismissedUntil = System.currentTimeMillis() + DISMISSED_FOR_MS
        show(null)
    }

    fun accept() {
        val taken = offer ?: return
        show(null)
        store.takeAlternative(taken.segmentIndex, taken.offer.route)
    }
}

/**
 * The web's `useAlternativeRoutes`: every 2 minutes while there's time to gain, asks for other ways to finish the segment
 * and offers the best for 10 s; dismissed or let run out, nothing is offered for 10 minutes.
 */
@Composable
fun rememberAlternativeRoutes(store: GuidanceStore, canvas: MapCanvasState, service: RerouteService): AlternativeRoutes {
    val scope = rememberCoroutineScope()
    val routes = remember(store, canvas) { AlternativeRoutes(store, canvas, service, scope) }
    DisposableEffect(routes) {
        onDispose {
            canvas.alternativeLine = null
            store.publishOffer(null)
        }
    }
    LaunchedEffect(store, routes) { store.state.map { it.route to it.signalLost }.distinctUntilChanged().collect { routes.show(null) } }
    LaunchedEffect(routes) {
        while (true) {
            delay(ALTERNATIVES_CHECK_INTERVAL_MS)
            if (routes.offer == null && System.currentTimeMillis() >= routes.dismissedUntil) routes.show(check(store, service))
        }
    }
    return routes
}

private suspend fun check(store: GuidanceStore, service: RerouteService): RouteOffer? {
    val choices = candidates(store, service, gated = true) ?: return null
    val mode = store.state.value.segments.getOrNull(choices.segmentIndex)?.mode ?: return null
    return chooseOffer(choices.candidates, mode, choices.remaining)?.let { RouteOffer(choices.segmentIndex, it) }
}

/** Other ways to finish the segment being followed; [gated] holds back on short stretches or near a turn, as offers do. */
internal suspend fun candidates(store: GuidanceStore, service: RerouteService, gated: Boolean): RouteChoices? {
    val state = store.state.value
    val route = state.route ?: return null
    val progress = state.progress ?: return null
    if (state.status != GuidanceStatus.Navigating || (gated && state.signalLost)) return null
    val puck = progress.puck
    val span = segmentAt(route, puck.s) ?: return null
    val segment = state.segments.getOrNull(span.index) ?: return null
    val end = segment.geometry.lastOrNull() ?: return null
    if (!canReroute(segment.mode)) return null
    val length = span.endDistance - span.startDistance
    val remaining = segment.duration * (if (length > 0) ((span.endDistance - puck.s) / length).coerceAtLeast(0.0) else 0.0)
    val toManeuver = progress.summary.distanceToNext?.takeIf { puck.speed > 0.5 }?.let { it / puck.speed } ?: Double.POSITIVE_INFINITY
    if (gated && !shouldCheckAlternatives(remaining, toManeuver)) return null
    val origin = puckOrigin(puck)
    val found = try {
        service.alternatives(origin.position, puck.bearing, puck.speed, end, segment.mode)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return null
    }
    if (store.state.value.route !== route || (gated && store.state.value.signalLost)) return null
    val candidates = found.mapNotNull { alternativeCandidate(it, route, puck.s) }
    return RouteChoices(span.index, candidates, currentCandidate(candidates), remaining)
}

/** `AlternativeOffer`: what the other way gains and via which street, in the shared offer card. */
@Composable
fun AlternativeOfferCard(offer: RouteOffer, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    OfferCard(offer, offerHeadline(offer.offer.reason, offer.offer.saved, t), offer.offer.via?.let { t("guidance.alternatives.via", mapOf("street" to it)) }, OFFER_SECONDS, onAccept, onDismiss, modifier)
}
