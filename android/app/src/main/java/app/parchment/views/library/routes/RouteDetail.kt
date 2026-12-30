package app.parchment.views.library.routes

import app.parchment.components.ui.groupedContainer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import app.parchment.components.sheet.SheetHeader
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import app.parchment.components.ui.copyText
import app.parchment.components.ui.shareLink
import app.parchment.components.directions.longDuration
import app.parchment.components.library.collections.Loading
import app.parchment.components.library.routes.RouteMenu
import app.parchment.components.map.RouteLineDrawing
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.DirectionsUrlState
import app.parchment.lib.directions.DirectionsUrlWaypoint
import app.parchment.lib.directions.serializeDirectionsQuery
import app.parchment.lib.geofile.geoFilename
import app.parchment.lib.library.GPX_MIME
import app.parchment.lib.library.routeBody
import app.parchment.lib.library.routeDirectionsMode
import app.parchment.lib.library.routeGpx
import app.parchment.components.library.routes.RouteClimbList
import app.parchment.components.library.routes.RouteInsights
import app.parchment.components.library.routes.RouteTurnList
import app.parchment.lib.library.routeArrowPieces
import app.parchment.lib.library.routeStats
import app.parchment.lib.library.segmentGeometry
import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.types.GeometryBounds
import app.parchment.types.RouteBody
import app.parchment.types.SavedRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** `RouteDetail.vue`, read-only: the header, the stats card, GPX and Directions, and the route's line on the map. */
@Composable
fun RouteDetail(route: Route.RouteDetail) {
    val container = LocalAppContainer.current
    val store = container.routesStore
    val map = LocalMapCanvasState.current
    val routes by store.routes.collectAsStateWithLifecycle()
    var loading by remember(route.id) { mutableStateOf(true) }

    LaunchedEffect(route.id) {
        container.accountScope.current.first { it != null }
        store.fetch(route.id)
        loading = false
    }
    val saved = routes.firstOrNull { it.id == route.id }
    val body = remember(saved) { saved?.let(::routeBody) }
    val geometry = body?.geometry?.takeIf { it.size > 1 }

    DisposableEffect(geometry, saved?.mode) {
        map.routeLine = geometry?.let { line ->
            RouteLineDrawing(line, saved!!.mode, routeArrowPieces(body.segments.map(::segmentGeometry), body.waypoints, line))
        }
        onDispose { map.routeLine = null }
    }
    LaunchedEffect(route.id, geometry != null) {
        geometry ?: return@LaunchedEffect
        map.fitBounds(GeometryBounds(geometry.minOf { it[1] }, geometry.minOf { it[0] }, geometry.maxOf { it[1] }, geometry.maxOf { it[0] }), FIT_MAX_ZOOM)
    }

    if (saved != null) return RouteContent(saved, body)
    Column(Modifier.fillMaxWidth()) {
    SheetHeader(t("library.entities.routes.title.singular").replaceFirstChar { it.uppercase() })
    when {
        loading -> Loading()
        else -> Text(
            t("library.routeDetail.notFound"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(vertical = 80.dp),
            textAlign = TextAlign.Center,
        )
    }
    }
}

@Composable
private fun RouteContent(saved: SavedRoute, body: RouteBody?) {
    val container = LocalAppContainer.current
    val store = container.routesStore
    val navigator = LocalAppNavigator.current
    val unreadable = saved.isPrivate && saved.body == null
    val subtitle = listOfNotNull(
        t("directions.modes.${saved.mode}"),
        t("library.privacy.schemes.user-e2ee.title").takeIf { saved.isPrivate },
        saved.description?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        SheetHeader(store.displayName(saved)) {
            RouteMenu(saved, onDeleted = navigator::back, deleteLabel = t("library.routeDetail.deleteRoute"))
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
            }
            item {
                if (unreadable) {
                    Text(t("library.routeDetail.unreadable"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
                } else {
                    Actions(saved, body)
                    StatsCard(saved, body)
                }
            }
            body?.geometry?.takeIf { !unreadable && it.size > 1 }?.let { line ->
                item { RouteClimbList(line, body.elevation, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) }
                item { RouteTurnList(line, body.segments, Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) }
            }
        }
    }
}

/** `RouteProfileStats` / `StatRow`: the distance first and largest, then duration, climb and descent when not zero. */
@Composable
internal fun StatsCard(saved: SavedRoute, body: RouteBody?) {
    val unitSystem by LocalAppContainer.current.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    val stats = routeStats(saved, body)
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(formatDistance(stats.distance, metric), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Stat("Clock", longDuration(stats.duration))
                stats.elevationGain?.takeIf { it != 0.0 }?.let { Stat("ArrowUpRight", formatElevation(it, metric)) }
                stats.elevationLoss?.takeIf { it != 0.0 }?.let { Stat("ArrowDownRight", formatElevation(it, metric)) }
            }
            body?.geometry?.takeIf { it.size > 1 }?.let { line ->
                RouteInsights(line, body.elevation, body.segments, saved.mode, Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Stat(icon: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        LucideIcon(icon, 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    }
}

/** Directions from the first to the last stop, GPX through the Storage Access Framework, the link for a shareable route, and More. */
@Composable
private fun Actions(saved: SavedRoute, body: RouteBody?) {
    val container = LocalAppContainer.current
    val store = container.routesStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = store.displayName(saved)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DirectionsButton(saved, body, t("directions.title"))
        if (!saved.isPrivate) {
            val copied = t("library.routeDetail.linkCopied")
            FilledTonalButton(
                onClick = {
                    val linked = saved.publicToken != null
                    scope.launch {
                        val url = store.shareLink(saved.id) ?: return@launch
                        if (linked) copyText(context, url, copied) else shareLink(context, url, name)
                    }
                },
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            ) {
                Icon(painterResource(if (saved.publicToken != null) R.drawable.ic_content_copy else R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t(if (saved.publicToken != null) "library.routeDetail.copyLink" else "general.share"))
            }
        }
        GpxButton(name, saved, body)
    }
}

/** Directions from the route's first to its last stop, in its mode. */
@Composable
internal fun DirectionsButton(saved: SavedRoute, body: RouteBody?, label: String) {
    val navigator = LocalAppNavigator.current
    val waypoints = body?.waypoints.orEmpty()
    Button(
        onClick = {
            val ends = listOf(waypoints.first(), waypoints.last()).map { DirectionsUrlWaypoint(it.lat, it.lng, it.name) }
            val query = serializeDirectionsQuery(DirectionsUrlState(ends, mode = routeDirectionsMode(saved.mode)))
            navigator.navigate(Route.Directions(query))
        },
        enabled = waypoints.size >= 2,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        LucideIcon("Navigation", 18.dp, tint = LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** GPX through the Storage Access Framework (13e's export). */
@Composable
internal fun GpxButton(name: String, saved: SavedRoute, body: RouteBody?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(GPX_MIME)) { uri ->
        if (uri == null || body == null) return@rememberLauncherForActivityResult
        val gpx = routeGpx(name, saved.description, saved.mode, body)
        scope.launch { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(gpx.encodeToByteArray()) } } }
    }
    FilledTonalButton(
        onClick = { export.launch(geoFilename(name, "gpx")) },
        enabled = !body?.geometry.isNullOrEmpty(),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        LucideIcon("Download", 18.dp, tint = LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(t("library.routeDetail.gpx"))
    }
}

internal const val FIT_MAX_ZOOM = 16.0
