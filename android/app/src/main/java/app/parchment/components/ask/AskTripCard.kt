package app.parchment.components.ask

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.DirectionsLoading
import app.parchment.components.directions.TripListRow
import app.parchment.components.library.routes.RouteRow
import app.parchment.lib.directions.signatureSegments
import app.parchment.lib.directions.tripSignature
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.AskEndpoint
import app.parchment.types.AskSaved
import app.parchment.types.AskTrip
import app.parchment.types.AskTripPlan

/** `AskTripCard.vue`: the trip the answer proposes, planned through Directions, with All ways and Open trip. */
@Composable
fun AskTripCard(trip: AskTrip, plan: AskTripPlan) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val allWays = { navigator.navigate(Route.Directions(container.directionsStore.query())) }
    when (plan) {
        AskTripPlan.Planning -> Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) { DirectionsLoading(Modifier.padding(vertical = 8.dp)) }
        AskTripPlan.Failed -> FilledTonalButton(onClick = allWays) {
            Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(trip.to.name?.let { t("ask.trip.directionsTo", mapOf("name" to it)) } ?: t("ask.trip.directions"))
        }
        is AskTripPlan.Planned -> plan.trips.trips.firstOrNull { it.id == plan.tripId }?.let { option ->
            val open = {
                val directions = container.directionsStore
                directions.selectTrip(option.id)
                navigator.navigate(Route.Trip(option.id, directions.query(), tripSignature(option.signatureSegments())))
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
                trip.stops?.takeIf { it.isNotEmpty() }?.let { Via(it) }
                TripListRow(option, hideType = false, onOpen = open)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    FilledTonalButton(onClick = allWays) { Text(t("ask.trip.allWays")) }
                    Button(onClick = open) { Text(t("ask.trip.open")) }
                }
            }
        }
    }
}

@Composable
private fun Via(stops: List<AskEndpoint>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tr = rememberTranslate()
    val text = stops.joinToString(", ") { stop ->
        (stop.name ?: tr("ask.trip.stop", emptyMap())) + (stop.minutes?.let { " · " + tr.plural("ask.trip.minutes", it, mapOf("count" to it.toString())) } ?: "")
    }
    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("ask.trip.via"), style = MaterialTheme.typography.bodySmall, color = muted)
        Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, tint = muted, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** `AskRouteCard.vue`: a route Ask saved to the library, fetched when the library doesn't hold it yet. */
@Composable
fun AskRouteCard(saved: AskSaved) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val routes by container.routesStore.routes.collectAsStateWithLifecycle()
    LaunchedEffect(saved.id) { if (container.routesStore.get(saved.id) == null) container.routesStore.fetch(saved.id) }
    val route = routes.firstOrNull { it.id == saved.id } ?: return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) { RouteRow(route, onOpen = { navigator.navigate(Route.RouteDetail(route.id)) }) }
}

/** A canvas Ask saved to the library, with Open. */
@Composable
fun AskCanvasRow(saved: AskSaved) {
    val navigator = LocalAppNavigator.current
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = CircleShape, modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_map), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(saved.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t("ask.canvas.saved"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = { navigator.navigate(Route.CanvasEditor(saved.id)) }) { Text(t("ask.canvas.open")) }
        }
    }
}
