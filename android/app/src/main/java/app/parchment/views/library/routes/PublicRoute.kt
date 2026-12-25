package app.parchment.views.library.routes

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.collections.Loading
import app.parchment.components.map.RouteLineDrawing
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.library.hydrateRoute
import app.parchment.lib.library.routeBody
import app.parchment.lib.library.routeModeIcon
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.GeometryBounds
import app.parchment.types.SavedRoute

/** `PublicRoute.vue`: a shared link's route, read without a session: its name, stats, GPX and line. */
@Composable
fun PublicRoute(route: Route.RoutePublic) {
    val container = LocalAppContainer.current
    val map = LocalMapCanvasState.current
    var loading by remember(route.token) { mutableStateOf(true) }
    var saved by remember(route.token) { mutableStateOf<SavedRoute?>(null) }

    LaunchedEffect(route.token) {
        val server = container.publicLinkServer ?: container.serverStore.selected.value
        val fetched = runCatching { container.publicLinksService.route(server, route.token) }.onFailure { Log.w("PublicRoute", "Couldn't open the link", it) }.getOrNull()?.route
        val me = container.authStore.me.value?.id
        saved = fetched?.let { if (me != null && it.userId == me) hydrateRoute(it, container.identityStore.seedForReading(), me) else it }
        loading = false
    }
    val body = remember(saved) { saved?.let(::routeBody) }
    val geometry = body?.geometry?.takeIf { it.size > 1 }
    DisposableEffect(geometry, saved?.mode) {
        map.routeLine = geometry?.let { RouteLineDrawing(it, saved!!.mode) }
        onDispose { map.routeLine = null }
    }
    LaunchedEffect(route.token, geometry != null) {
        geometry ?: return@LaunchedEffect
        map.fitBounds(GeometryBounds(geometry.minOf { it[1] }, geometry.minOf { it[0] }, geometry.maxOf { it[1] }, geometry.maxOf { it[0] }), FIT_MAX_ZOOM)
    }

    val shown = saved
    when {
        loading -> Column {
            Title("Route", t("library.publicRoute.shared"), null)
            Loading()
        }
        shown == null -> EmptyState(t("library.publicRoute.gone.title"), t("library.publicRoute.gone.description")) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null)
        }
        else -> {
            val name = body?.name?.takeIf { it.isNotEmpty() } ?: shown.name?.takeIf { it.isNotEmpty() } ?: t("library.publicRoute.title.${shown.mode}")
            LazyColumn(Modifier.fillMaxWidth()) {
                item { Title(routeModeIcon(shown.mode), name, cssColor(getTravelModeColor(shown.mode))) }
                item { StatsCard(shown, body) }
                item {
                    Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DirectionsButton(shown, body, t("library.publicRoute.directions"))
                        GpxButton(name, shown, body)
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(icon: String, text: String, tint: androidx.compose.ui.graphics.Color?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LucideIcon(icon, 20.dp, tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
