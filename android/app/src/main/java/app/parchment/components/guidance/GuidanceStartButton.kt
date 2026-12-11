package app.parchment.components.guidance

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.rememberNowMs
import app.parchment.lib.guidance.PositionFix
import app.parchment.lib.guidance.RouteSegment
import app.parchment.lib.guidance.StartEligibility
import app.parchment.lib.guidance.legDestination
import app.parchment.lib.guidance.legSegments
import app.parchment.lib.guidance.startEligibility
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.TripOption

private const val ELIGIBILITY_TICK_MS = 15_000L

/** The trip page's Start, or Preview when the traveller is away from the route (`useStartEligibility`). No navigable leg, no button. */
@Composable
fun GuidanceStartButton(trip: TripOption, starter: GuidanceStarter, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val guidance by container.guidanceStore.state.collectAsStateWithLifecycle()
    val leg = remember(trip, guidance.completedLegs) { container.guidanceStore.legToStart(trip) } ?: return
    val segments = remember(trip, leg) { legSegments(trip, leg) }
    val now = rememberNowMs(ELIGIBILITY_TICK_MS)
    val eligibility = remember(segments, now) {
        val fix = lastKnownLocation(context)?.let { PositionFix(Coordinates(it.latitude, it.longitude), it.accuracy.toDouble(), it.time) }
        startEligibility(segments.map { RouteSegment(it.mode, it.geometry) }, fix, now.toLong())
    }
    val pill = modifier.heightIn(min = 40.dp).widthIn(max = 280.dp)

    if (eligibility == StartEligibility.Preview) {
        FilledTonalButton(
            onClick = {
                container.routePreviewStore.open(trip, leg)
                navigator.navigate(Route.RoutePreview)
            },
            modifier = pill,
        ) {
            Icon(painterResource(R.drawable.ic_map), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(t("guidance.preview.action"))
        }
    } else {
        Button(onClick = { starter.start(trip, leg) }, modifier = pill) {
            Icon(painterResource(R.drawable.ic_navigation), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            val place = legDestination(segments)
            Text(if (place != null) t("directions.goTo", mapOf("place" to place)) else t("guidance.start"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
