package app.parchment.components.place

import app.parchment.components.ui.baseContainer
import app.parchment.components.place.header.rememberPinPlace
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.components.place.details.UnmappedPlaceCard
import app.parchment.lib.place.unmappedPlace
import app.parchment.components.offline.OfflineDataNotice

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import app.parchment.components.library.bookmarks.PlaceSaveButton

import app.parchment.components.library.bookmarks.PlaceCollections

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryScrollableTabRow
import app.parchment.components.ui.LocalTabShift
import app.parchment.components.ui.rememberTabShift
import app.parchment.components.ui.tabShift
import androidx.compose.material3.Tab
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.parchment.LocalAppContainer
import app.parchment.router.LocalMapCanvasState
import app.parchment.components.place.details.BrandSeeAllChip
import app.parchment.components.place.details.NearbyCategories
import app.parchment.components.place.details.placeBrand
import app.parchment.components.place.booking.PlaceBooking
import app.parchment.components.place.listings.PlaceListings
import app.parchment.components.place.reviews.ReviewsSection
import app.parchment.components.place.reviews.canReview
import app.parchment.components.place.reviews.mangroveClientId
import app.parchment.components.place.widgets.OsmTagsWidget
import app.parchment.components.place.widgets.PlaceBikeshare
import app.parchment.components.place.widgets.RelatedPager
import app.parchment.components.place.widgets.RelatedPlacesPreview
import app.parchment.components.place.widgets.WidgetSkeleton
import app.parchment.components.place.widgets.TransitBoard
import app.parchment.components.place.widgets.rememberLoadLater
import app.parchment.components.place.widgets.rememberTransitBoard
import app.parchment.components.transit.departures.PlaceTransitCard
import app.parchment.components.transit.departures.StopDeparturesTab
import app.parchment.components.timeline.PlaceVisitsPlaceholder
import app.parchment.components.timeline.PlaceVisitsSummary
import app.parchment.components.timeline.placeVisitsTab
import app.parchment.components.timeline.rememberPlaceVisitRequest
import app.parchment.types.PlaceVisitHistory
import app.parchment.components.transit.departures.TransferStation
import app.parchment.components.transit.departures.TransitStopState
import app.parchment.components.transit.departures.at
import app.parchment.components.transit.departures.hasBoard
import app.parchment.components.transit.departures.rememberTransitClock
import app.parchment.components.transit.departures.rememberTransitStop
import app.parchment.lib.place.getStationRoute
import app.parchment.router.Route
import java.time.Instant
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.ui.EmptyState
import app.parchment.components.place.widgets.WidgetState
import app.parchment.components.place.widgets.hasResults
import app.parchment.components.place.widgets.relatedHeading
import app.parchment.components.place.widgets.relatedPlacesTab
import app.parchment.components.place.widgets.rememberWidgetStates
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.decode
import app.parchment.lib.place.descriptorKey
import app.parchment.lib.place.relatedTabId
import app.parchment.lib.place.relatedTabOrder
import app.parchment.types.BikeshareStatus
import app.parchment.types.NearbyCategory
import app.parchment.types.PlaceBrand
import app.parchment.types.RelatedPlacesData
import app.parchment.types.WidgetDataType
import app.parchment.types.WidgetDescriptor
import app.parchment.types.WidgetType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.details.DetailHandlers
import app.parchment.components.place.details.DetailsList
import app.parchment.components.place.gallery.PlaceGallery
import app.parchment.components.place.header.PlaceActions
import app.parchment.components.place.header.PlaceTravelTime
import app.parchment.components.place.header.PlaceHeader
import app.parchment.components.place.sources.PlaceSources
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.galleryPhotos
import app.parchment.lib.place.placeWebsites
import app.parchment.stores.place.PlaceFailure
import app.parchment.types.DisplayChip
import app.parchment.types.Place

private val SIDE = 16.dp
private val HEADER_GAP = 12.dp

/** The action buttons' 48 dp touch targets add 4 dp above their 40 dp pills. */
private val TOUCH_OVERHANG = 4.dp
private val BLOCK_GAP = 16.dp

/** Sheet left showing below the actions at peek. */
private val PEEK_MARGIN = 12.dp

/** What the panel's controls do, supplied by the view that owns the route and the map. */
class PlacePanelActions(
    val onDirections: () -> Unit,
    val onPlanRoute: () -> Unit,
    val onEdit: (() -> Unit)?,
    val onCategory: (() -> Unit)?,
    val onChip: (DisplayChip) -> Unit,
    val onRetry: () -> Unit,
    val shareUrl: String,
    val details: DetailHandlers,
    val onSelectTab: (String) -> Unit,
    val onOpenPlace: (Place) -> Unit,
    val onBrand: (PlaceBrand) -> Unit,
    val onNearby: (NearbyCategory) -> Unit,
    val onOpenRoute: (Route) -> Unit,
)

/** What a page built on the place panel shows in place of the place's own header and actions (My location). */
class PlacePanelSlots(
    val header: @Composable (modifier: Modifier, trailing: @Composable () -> Unit) -> Unit,
    val actions: @Composable (sideInset: Dp) -> Unit,
)

private const val OVERVIEW = "overview"
private const val REVIEWS = "reviews"
private const val TRANSIT = "transit"
private const val VISITS = "visits"
private const val TAB_BAR_KEY = "tabs"

/** A tab in the bar: its `?tab=` id, label and an optional count badge. */
private data class PlaceTab(val id: String, val label: String, val count: Int? = null)

/** A related-places widget with something to show, and the tab it adds. */
private class RelatedWidget(val descriptor: WidgetDescriptor, val data: RelatedPlacesData, val tabId: String, val heading: String)

/**
 * The web's `PlacePanel`, laid out as Google Maps' place sheet: the header with the sheet's back and close level
 * with the name and the action pills (together the peek, reported through [onPeek]), a tab bar once there's more
 * than an Overview, the photos, then the tab. Overview holds the details, the server's widgets, See all brand and
 * Find nearby; the sources stay under every tab.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlacePanel(
    place: Place?,
    loading: Boolean,
    failure: PlaceFailure?,
    distanceMetres: Double?,
    metric: Boolean,
    tab: String?,
    complex: Boolean,
    actions: PlacePanelActions,
    onPeek: (Dp) -> Unit,
    travelTime: PlaceTravelTime? = null,
    shownOffline: Boolean = false,
    slots: PlacePanelSlots? = null,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val density = LocalDensity.current
    val permissions by LocalAppContainer.current.authStore.permissions.collectAsStateWithLifecycle()
    val canSave = "library:write" in permissions
    val service = LocalAppContainer.current.placeService
    val list = rememberLazyListState()

    val descriptors = place?.widgets.orEmpty()
    val widgetStates = rememberWidgetStates(descriptors, complex)
    val related = descriptors.filter { it.type == WidgetType.RELATED_PLACES }.mapNotNull { descriptor ->
        val data = (widgetStates[descriptorKey(descriptor)] as? WidgetState.Loaded)?.response?.decode<RelatedPlacesData>()
        data?.takeIf { it.hasResults() }?.let { RelatedWidget(descriptor, it, relatedTabId(it.strategy), relatedHeading(it.strategy, place?.name?.value, t)) }
    }
    val reviewCount = place?.reviews?.size ?: 0
    val integrations by LocalAppContainer.current.integrationsStore.records.collectAsStateWithLifecycle()
    val placeStore = LocalAppContainer.current.placeStore
    val askOffered = rememberAskOffered()
    val board = rememberTransitBoard(descriptors.firstOrNull { it.type == WidgetType.TRANSIT }, complex)
    val transitInfo = board.info?.takeIf { it.hasBoard }
    val now = rememberTransitClock()
    val transitStop = transitInfo?.let { rememberTransitStop(it, now) }
    PublishStopService(transitInfo?.stopId, transitStop?.running)
    val visitsStore = LocalAppContainer.current.placeVisitsStore
    val visitsState by visitsStore.state.collectAsStateWithLifecycle()
    val visitRequest = rememberPlaceVisitRequest(place)
    LaunchedEffect(visitRequest) { visitsStore.load(visitRequest) }
    val visits = visitsState.visits(visitRequest)
    val tabs = buildList {
        add(PlaceTab(OVERVIEW, t("place.tabs.overview", emptyMap())))
        if (reviewCount > 0 || (place != null && canReview(place, mangroveClientId(integrations)))) {
            add(PlaceTab(REVIEWS, t("place.tabs.reviews", emptyMap()), reviewCount.takeIf { it > 0 }))
        }
        if (transitInfo != null) add(PlaceTab(TRANSIT, t("place.transit.departures", emptyMap())))
        related.sortedBy { relatedTabOrder(it.data.strategy) }.forEach { add(PlaceTab(it.tabId, it.heading)) }
        if (visits != null) add(PlaceTab(VISITS, t("place.tabs.visits", emptyMap())))
    }
    val active = tabs.firstOrNull { it.id == tab }?.id ?: OVERVIEW
    val activeRelated = related.firstOrNull { it.tabId == active }
    val pager = activeRelated?.let { remember(it.data, it.descriptor) { RelatedPager(it.data, it.descriptor, service) } }

    val loadLater = rememberLoadLater(board)
    val tabShift = rememberTabShift(tabs.indexOfFirst { it.id == active }.coerceAtLeast(0))
    Box(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalTabShift provides tabShift) {
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            when {
                place != null -> {
                    item(key = "peek") {
                        Column(
                            Modifier
                                .onSizeChanged { onPeek(with(density) { it.height.toDp() } + PEEK_MARGIN) }
                                .layout { measurable, constraints ->
                                    // The next block's gap is measured from the pills, not their touch targets.
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height - TOUCH_OVERHANG.roundToPx()) { placeable.place(0, 0) }
                                },
                            verticalArrangement = Arrangement.spacedBy(HEADER_GAP - TOUCH_OVERHANG),
                        ) {
                            if (slots != null) {
                                slots.header(Modifier.padding(start = SIDE, end = 4.dp)) { SheetHeaderControls() }
                                slots.actions(SIDE)
                            } else {
                                PlaceHeader(
                                    place,
                                    distanceMetres,
                                    metric,
                                    stationLines = transitStop?.lines.orEmpty(),
                                    stationAt = transitInfo?.at,
                                    stationFeedId = transitInfo?.feedId,
                                    onCategoryClick = actions.onCategory,
                                    modifier = Modifier.padding(start = SIDE, end = 4.dp),
                                    trailing = { SheetHeaderControls() },
                                )
                                val phone = place.contactInfo.phone?.value
                                val website = placeWebsites(place).firstOrNull()
                                PlaceActions(
                                    canRoute = place.geometry != null,
                                    shareUrl = actions.shareUrl,
                                    shareTitle = place.name?.value ?: place.placeType?.value.orEmpty(),
                                    onDirections = actions.onDirections,
                                    onPlanRoute = actions.onPlanRoute,
                                    onEdit = actions.onEdit,
                                    onCall = phone?.let { { actions.details.openLink("tel:$it") } },
                                    onWebsite = website?.let { { actions.details.openUrl(it) } },
                                    save = if (canSave && place.externalIds.isNotEmpty()) { { PlaceSaveButton(place) } } else null,
                                    sideInset = SIDE,
                                    travelTime = travelTime,
                                    onAsk = if (askOffered && place.id.isNotEmpty()) {
                                        { actions.onOpenRoute(Route.Ask(placeId = place.id, placeName = place.name?.value)) }
                                    } else null,
                                    onAddToHome = rememberPinPlace(place.name?.value ?: place.placeType?.value),
                                )
                            }
                        }
                    }
                    if (shownOffline) item(key = "offline-notice") {
                        OfflineDataNotice(t("offlineMaps.notice.place", emptyMap()), Modifier.padding(start = SIDE, end = SIDE, top = 12.dp))
                    }
                    if (loading) {
                        section("loading") { LoadingSkeleton() }
                    } else {
                        if (tabs.size > 1) stickyHeader(key = TAB_BAR_KEY) { TabBar(tabs, active, actions.onSelectTab) }
                        val photos = galleryPhotos(place)
                        if (photos.isNotEmpty()) section("gallery") { PlaceGallery(photos, place.name?.value.orEmpty()) }
                        val openStation: (TransferStation) -> Unit = { station ->
                            getStationRoute(station.name, station.lat, station.lng, station.osm)?.let(actions.onOpenRoute)
                        }
                        when {
                            active == REVIEWS -> section("reviews", tabbed = true) { ReviewsSection(place, actions.details.openUrl, placeStore::refresh) }
                            active == TRANSIT && transitInfo != null -> section("transit", tabbed = true) {
                                if (board.offline) DeparturesNotice()
                                StopDeparturesTab(
                                    transitInfo, board.later, now, metric,
                                    onLoadLater = loadLater,
                                    onOpenStation = openStation,
                                    openUrl = actions.details.openUrl,
                                    modifier = Modifier.padding(horizontal = SIDE),
                                )
                            }
                            active == VISITS && visits != null -> {
                                item(key = "visits-top") { Spacer(Modifier.height(4.dp)) }
                                placeVisitsTab(visits, SIDE, { tabShift() }) { day -> actions.onOpenRoute(Route.Timeline(day)) }
                            }
                            pager != null -> {
                                item(key = "related-top") { Spacer(Modifier.height(4.dp)) }
                                relatedPlacesTab(pager, actions.onOpenPlace)
                            }
                            else -> overview(
                                place, descriptors, widgetStates, related, metric, actions, underTabs = tabs.size > 1,
                                transit = TransitSection(board, transitStop, now, openStation),
                                visits = VisitsSection(visits, visitsState.isLoading(visitRequest)) { actions.onSelectTab(VISITS) },
                            )
                        }
                        section("sources") { PlaceSources(place.sources, actions.details.openUrl, Modifier.padding(horizontal = SIDE)) }
                        item(key = "listings") { PlaceListings(place, metric, placeStore::refresh, Modifier.padding(start = SIDE, end = SIDE, top = BLOCK_GAP)) }
                    }
                }
                loading -> item(key = "loading") {
                    Column {
                        // Clear of the sheet's controls.
                        Spacer(Modifier.height(48.dp))
                        LoadingSkeleton()
                    }
                }
                else -> item(key = "unavailable") { Unavailable(failure == PlaceFailure.Offline, actions.onRetry) }
            }
            item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
        }
        }
        if (place == null) Box(Modifier.align(Alignment.TopEnd).padding(end = 4.dp)) { SheetHeaderControls() }
    }
}

/** An item [BLOCK_GAP] below the one before it; a [tabbed] one belongs to the open tab and moves when it changes. */
private fun LazyListScope.section(key: String, tabbed: Boolean = false, content: @Composable () -> Unit) = item(key = key) {
    Box(Modifier.padding(top = BLOCK_GAP).then(if (tabbed) Modifier.tabShift() else Modifier)) { content() }
}

/** Details, the server's widgets in its order, See all brand, then Find nearby, each group divided from the next. */
private fun LazyListScope.overview(
    place: Place,
    descriptors: List<WidgetDescriptor>,
    widgetStates: Map<String, WidgetState>,
    related: List<RelatedWidget>,
    metric: Boolean,
    actions: PlacePanelActions,
    underTabs: Boolean,
    transit: TransitSection,
    visits: VisitsSection,
) {
    item(key = "booking") {
        PlaceBooking(place, actions.details.openUrl, Modifier.padding(start = SIDE, end = SIDE, top = if (underTabs) 12.dp else BLOCK_GAP).tabShift())
    }
    unmappedPlace(place)?.let { unmapped ->
        item(key = "unmapped") { UnmappedPlaceCard(unmapped, Modifier.padding(start = SIDE, end = SIDE, top = if (underTabs) 12.dp else BLOCK_GAP).tabShift()) }
    }
    // The tab bar's own rule already divides Details from what's above.
    item(key = "details") {
        if (underTabs) Box(Modifier.padding(top = 8.dp).tabShift()) { DetailsList(place, actions.details, actions.onChip) }
        else DividedSection { DetailsList(place, actions.details, actions.onChip) }
    }
    when {
        visits.loading -> item(key = "visits") { DividedSection { PlaceVisitsPlaceholder(VISITS_PLACEHOLDER, SIDE) } }
        visits.history != null -> item(key = "visits") { DividedSection { PlaceVisitsSummary(visits.history, visits.open, SIDE) } }
    }
    descriptors.forEach { descriptor ->
        val key = descriptorKey(descriptor)
        val content: (@Composable () -> Unit)? = when (val state = widgetStates[key]) {
            WidgetState.Loading -> if (descriptor.dataType == WidgetDataType.ASYNC) {
                { WidgetSkeleton(descriptor, Modifier.padding(horizontal = SIDE)) }
            } else {
                null
            }
            null -> if (descriptor.type == WidgetType.TRANSIT) transit.content(descriptor, metric, actions) else null
            is WidgetState.Loaded -> when (descriptor.type) {
                WidgetType.RELATED_PLACES -> related.firstOrNull { it.descriptor == descriptor }?.let { widget ->
                    { RelatedPlacesPreview(widget.data, widget.heading, { actions.onSelectTab(widget.tabId) }, actions.onOpenPlace, SIDE) }
                }
                WidgetType.OSM_TAGS -> state.response.decode<Map<String, String>>()?.takeIf { it.isNotEmpty() }?.let { tags ->
                    { OsmTagsWidget(tags, metric, actions.details) }
                }
                WidgetType.BIKESHARE -> state.response.decode<BikeshareStatus>()?.let { status ->
                    { PlaceBikeshare(status, Modifier.padding(horizontal = SIDE)) }
                }
                else -> null
            }
        }
        content?.let { item(key = "widget-$key") { DividedSection(content = it) } }
    }
    item(key = "saved-in") { PlaceCollections(place, Modifier.padding(start = SIDE, end = SIDE, top = BLOCK_GAP).tabShift()) }
    placeBrand(place)?.let { brand -> section("brand", tabbed = true) { BrandSeeAllChip(brand, { actions.onBrand(brand) }, Modifier.padding(horizontal = SIDE)) } }
    place.nearbyCategories?.takeIf { it.isNotEmpty() }?.let { categories ->
        item(key = "nearby") { DividedSection { NearbyCategories(categories, actions.onNearby, Modifier.padding(horizontal = SIDE)) } }
    }
}

/** 18b's row in Overview: a placeholder while the first answer is pending, then the summary. */
private class VisitsSection(val history: PlaceVisitHistory?, val loading: Boolean, val open: () -> Unit)

private val VISITS_PLACEHOLDER = 120.dp

/** The stop's board in Overview: a skeleton while the first answer loads, then the departures section. */
private class TransitSection(val board: TransitBoard, val stop: TransitStopState?, val now: Instant, val openStation: (TransferStation) -> Unit) {
    fun content(descriptor: WidgetDescriptor, metric: Boolean, actions: PlacePanelActions): (@Composable () -> Unit)? {
        val info = board.info
        return when {
            board.loading && info == null -> { { WidgetSkeleton(descriptor, Modifier.padding(horizontal = SIDE)) } }
            info != null && info.hasBoard && stop != null -> {
                {
                    if (board.offline) DeparturesNotice()
                    PlaceTransitCard(
                        info, stop.departures, now, metric,
                        onOpenTab = { actions.onSelectTab(TRANSIT) },
                        onOpenStation = openStation,
                        modifier = Modifier.padding(horizontal = SIDE),
                    )
                }
            }
            else -> null
        }
    }
}

@Composable
private fun DeparturesNotice() {
    OfflineDataNotice(rememberTranslate()("offlineMaps.notice.departures", emptyMap()), Modifier.padding(start = SIDE, end = SIDE, bottom = 8.dp))
}

/** A group under a divider, as the Details groups are. */
@Composable
private fun DividedSection(content: @Composable () -> Unit) {
    Column(Modifier.tabShift()) {
        HorizontalDivider(Modifier.padding(top = BLOCK_GAP, bottom = 8.dp))
        content()
    }
}

/**
 * Material's scrollable primary tabs, which keep the selected tab centred. The bar pins under the sheet's top as the
 * panel scrolls, on the sheet's own opaque surface so rows never show through it.
 */
@Composable
private fun TabBar(tabs: List<PlaceTab>, active: String, onSelect: (String) -> Unit) {
    Box(Modifier.background(MaterialTheme.colorScheme.baseContainer).padding(top = 4.dp)) {
        PrimaryScrollableTabRow(
            selectedTabIndex = tabs.indexOfFirst { it.id == active }.coerceAtLeast(0),
            containerColor = Color.Transparent,
            edgePadding = SIDE,
        ) {
            tabs.forEach { tab ->
                Tab(
                    selected = tab.id == active,
                    onClick = { onSelect(tab.id) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tab.label, maxLines = 1)
                            tab.count?.let { Badge { Text(it.toString()) } }
                        }
                    },
                )
            }
        }
    }
}


@Composable
private fun LoadingSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(BLOCK_GAP)) {
        Box(Modifier.fillMaxWidth().height(192.dp).shimmer(RoundedCornerShape(8.dp)))
        Column(Modifier.padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f, 0.92f, 0.75f).forEach { Box(Modifier.fillMaxWidth(it).height(14.dp).shimmer(RoundedCornerShape(4.dp))) }
        }
        Column(Modifier.padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.6f, 0.45f).forEach { Box(Modifier.fillMaxWidth(it).height(10.dp).shimmer(RoundedCornerShape(4.dp))) }
        }
    }
}

@Composable
private fun Unavailable(offline: Boolean, onRetry: () -> Unit) {
    EmptyState(
        title = stringResource(if (offline) R.string.offline__emptyState__title else R.string.place__unavailable__title),
        description = stringResource(if (offline) R.string.offline__emptyState__description else R.string.place__unavailable__description),
        action = if (offline) stringResource(R.string.offline__retry) to onRetry else null,
    ) {
        Icon(painterResource(if (offline) R.drawable.ic_wifi_off else R.drawable.ic_location_off), contentDescription = null, modifier = Modifier.size(32.dp))
    }
}

/** Gives the map this board's running lines, so the station's bullets there fade as the header's do. */
@Composable
private fun PublishStopService(stopId: String?, running: Set<String>?) {
    val canvas = LocalMapCanvasState.current
    DisposableEffect(stopId, running) {
        if (stopId != null && running != null) canvas.stopService[STOP_SERVICE_SOURCE] = mapOf(stopId to running)
        else canvas.stopService.remove(STOP_SERVICE_SOURCE)
        onDispose { canvas.stopService.remove(STOP_SERVICE_SOURCE) }
    }
}

private const val STOP_SERVICE_SOURCE = "place"
