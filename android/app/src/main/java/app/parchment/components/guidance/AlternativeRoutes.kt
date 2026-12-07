package app.parchment.components.guidance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.ALTERNATIVES_CHECK_INTERVAL_MS
import app.parchment.lib.guidance.AlternativeOffer
import app.parchment.lib.guidance.OfferReason
import app.parchment.lib.guidance.alternativeCandidate
import app.parchment.lib.guidance.chooseOffer
import app.parchment.lib.guidance.coordinates
import app.parchment.lib.guidance.puckOrigin
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.shouldCheckAlternatives
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.services.guidance.RerouteService
import app.parchment.services.guidance.canReroute
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.GuidanceStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private const val OFFER_SECONDS = 10
private const val DISMISSED_FOR_MS = 10 * 60_000L

/** A faster way to finish segment [segmentIndex], on offer. */
data class RouteOffer(val segmentIndex: Int, val offer: AlternativeOffer<JsonObject>)

@Stable
class AlternativeRoutes internal constructor(private val store: GuidanceStore, private val canvas: MapCanvasState) {
    var offer by mutableStateOf<RouteOffer?>(null)
        private set
    internal var dismissedUntil = 0L

    internal fun show(next: RouteOffer?) {
        offer = next
        canvas.alternativeLine = (next?.offer?.route?.get("geometry") as? JsonArray)?.let(::coordinates)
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
    val routes = remember(store, canvas) { AlternativeRoutes(store, canvas) }
    DisposableEffect(routes) { onDispose { canvas.alternativeLine = null } }
    LaunchedEffect(store.state.value.route) { routes.show(null) }
    LaunchedEffect(routes) {
        while (true) {
            delay(ALTERNATIVES_CHECK_INTERVAL_MS)
            if (routes.offer == null && System.currentTimeMillis() >= routes.dismissedUntil) routes.show(check(store, service))
        }
    }
    return routes
}

private suspend fun check(store: GuidanceStore, service: RerouteService): RouteOffer? {
    val state = store.state.value
    val route = state.route ?: return null
    val progress = state.progress ?: return null
    if (state.status != GuidanceStatus.Navigating) return null
    val puck = progress.puck
    val span = segmentAt(route, puck.s) ?: return null
    val segment = state.segments.getOrNull(span.index) ?: return null
    val end = segment.geometry.lastOrNull() ?: return null
    if (!canReroute(segment.mode)) return null
    val length = span.endDistance - span.startDistance
    val remaining = segment.duration * (if (length > 0) ((span.endDistance - puck.s) / length).coerceAtLeast(0.0) else 0.0)
    val toManeuver = progress.summary.distanceToNext?.takeIf { puck.speed > 0.5 }?.let { it / puck.speed } ?: Double.POSITIVE_INFINITY
    if (!shouldCheckAlternatives(remaining, toManeuver)) return null
    val origin = puckOrigin(puck)
    val found = try {
        service.alternatives(origin.position, puck.bearing, puck.speed, end, segment.mode)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return null
    }
    if (store.state.value.route !== route) return null
    val candidates = found.mapNotNull { alternativeCandidate(it, route, puck.s) }
    return chooseOffer(candidates, segment.mode, remaining)?.let { RouteOffer(span.index, it) }
}

/** `AlternativeOffer`: what the other way gains, via which street, Switch, and a close button whose ring runs out. */
@Composable
fun AlternativeOfferCard(offer: RouteOffer, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val remaining = remember(offer) { Animatable(1f) }
    LaunchedEffect(offer) {
        remaining.animateTo(0f, tween(OFFER_SECONDS * 1000, easing = LinearEasing))
        onDismiss()
    }
    val headline = when (offer.offer.reason) {
        OfferReason.Faster -> t("guidance.alternatives.faster", mapOf("duration" to formatDurationCompact(offer.offer.saved)))
        else -> t("guidance.alternatives.${offer.offer.reason.id}")
    }
    ElevatedCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(headline, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                offer.offer.via?.let {
                    Text(t("guidance.alternatives.via", mapOf("street" to it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(onClick = onAccept, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.alternatives.switch")) }
            val close = t("guidance.menu.close")
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).semantics { contentDescription = close }) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { remaining.value }, modifier = Modifier.size(40.dp), strokeWidth = 2.dp, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    LucideIcon("X", 18.dp)
                }
            }
        }
    }
}
