package app.parchment.views.mylocation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.guidance.rememberGuidanceStarter
import app.parchment.components.location.rememberLiveLocation
import app.parchment.components.place.PlacePanel
import app.parchment.components.place.PlacePanelActions
import app.parchment.components.place.PlacePanelSlots
import app.parchment.components.place.details.DetailHandlers
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.copyText
import app.parchment.components.ui.openInAppBrowser
import app.parchment.components.ui.shareLink
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.getPlaceRoute
import app.parchment.lib.place.myLocationAccuracy
import app.parchment.lib.place.myLocationLabel
import app.parchment.lib.place.pointPlace
import app.parchment.lib.router.RoutePath
import app.parchment.router.AppNavigator
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.directions.DirectionsStore
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.views.map.LocalSheetPeek

/**
 * `MyLocation.vue`: the place panel for where the user is, headed by how precise the fix is, with free roam and
 * Directions from here.
 */
@Composable
fun MyLocation(route: Route) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val reportPeek = LocalSheetPeek.current
    val t = rememberTranslate()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val metric = units == UnitSystem.Metric

    val fix = rememberLiveLocation()
    val position = fix?.let { Coordinates(it.latitude, it.longitude) }
    var resolved by remember { mutableStateOf<Place?>(null) }
    var resolving by remember { mutableStateOf(false) }
    LaunchedEffect(position != null) {
        if (position == null || resolved != null) return@LaunchedEffect
        resolving = true
        resolved = runCatching { container.placeService.fetch(mapOf("lat" to position.lat.toString(), "lng" to position.lng.toString(), "inside" to "true")) }.getOrNull()
        resolving = false
    }

    val shareUrl = position?.let { ServerPreset.webOriginFor(server) + RoutePath.format(Route.PlaceCoords(it.lat, it.lng)) }
    val directions = container.directionsStore
    val actions = remember(shareUrl) {
        PlacePanelActions(
            onDirections = { openDirections(container.directionsStore, navigator) },
            onPlanRoute = { openDirections(container.directionsStore, navigator) },
            onEdit = null,
            onCategory = null,
            onChip = {},
            onRetry = {},
            shareUrl = shareUrl.orEmpty(),
            details = DetailHandlers(
                openUrl = { url -> openInAppBrowser(context, url) },
                openLink = { uri -> runCatching { uriHandler.openUri(uri) } },
                copy = { text, message -> copyText(context, text, message) },
            ),
            onSelectTab = {},
            onOpenPlace = { place -> navigator.navigate(getPlaceRoute(place.id)) },
            onBrand = {},
            onNearby = { category ->
                navigator.navigate(Route.SearchResults(categoryId = category.presetId, categoryName = category.name, categoryIconCategory = category.iconCategory))
            },
            onOpenRoute = navigator::navigate,
        )
    }

    val label = myLocationLabel(resolved, position)
    val accuracy = myLocationAccuracy(fix?.takeIf { it.hasAccuracy() }?.accuracy?.toDouble(), metric)
    val subtitle = when {
        label == null -> t("guidance.waitingForLocation")
        accuracy == null -> label
        else -> "$label · ${t("myLocation.accuracy", mapOf("distance" to "${accuracy.value} ${t("guidance.units.${accuracy.unit.id}")}"))}"
    }
    val freeMode by container.freeRoamMode.collectAsStateWithLifecycle()
    val starter = rememberGuidanceStarter()

    PlacePanel(
        // Without a fix there's still a page: the waiting line and the actions, over the loading placeholder.
        place = position?.let { resolved ?: pointPlace(it) } ?: Place(id = ""),
        loading = resolving || position == null,
        failure = null,
        distanceMetres = null,
        metric = metric,
        tab = null,
        complex = false,
        actions = actions,
        onPeek = { reportPeek(route, it) },
        slots = PlacePanelSlots(
            header = { modifier, trailing -> Header(t("myLocation.title"), subtitle, modifier, trailing) },
            actions = { side ->
                Actions(
                    mode = freeMode,
                    located = position != null,
                    sideInset = side,
                    onRoam = { starter.roam(it) },
                    onDirections = { openDirections(directions, navigator) },
                    onShare = shareUrl?.let { url -> { shareLink(context, url, t("myLocation.title")) } },
                )
            },
        ),
    )
}

private fun openDirections(store: DirectionsStore, navigator: AppNavigator) {
    store.currentLocationStop()?.let { store.setStop(0, it) }
    navigator.navigate(Route.Directions(store.query()))
}

@Composable
private fun Header(title: String, subtitle: String, modifier: Modifier, trailing: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            Box { trailing() }
        }
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Free roam in the remembered mode as a split button with the other two in its menu, then Directions and Share. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Actions(
    mode: FreeMode,
    located: Boolean,
    sideInset: Dp,
    onRoam: (FreeMode) -> Unit,
    onDirections: () -> Unit,
    onShare: (() -> Unit)?,
) {
    val t = rememberTranslate()
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = sideInset),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.LeadingButton(onClick = { onRoam(mode) }, enabled = located) {
                        LucideIcon(getModeIcon(mode.id), ButtonDefaults.IconSize)
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(t("guidance.free.start.${mode.id}"))
                    }
                },
                trailingButton = {
                    val label = t("guidance.free.otherModes")
                    SplitButtonDefaults.TrailingButton(
                        checked = menuOpen,
                        onCheckedChange = { menuOpen = it },
                        enabled = located,
                        modifier = Modifier.semantics { contentDescription = label },
                    ) {
                        Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(SplitButtonDefaults.TrailingIconSize))
                    }
                },
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                FreeMode.entries.filter { it != mode }.forEach { other ->
                    DropdownMenuItem(
                        text = { Text(t("guidance.free.start.${other.id}")) },
                        leadingIcon = { LucideIcon(getModeIcon(other.id), 20.dp) },
                        onClick = {
                            menuOpen = false
                            onRoam(other)
                        },
                    )
                }
            }
        }
        FilledTonalButton(onClick = onDirections, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(t("directions.directions"))
        }
        FilledTonalButton(onClick = { onShare?.invoke() }, enabled = onShare != null, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(t("general.share"))
        }
    }
}
