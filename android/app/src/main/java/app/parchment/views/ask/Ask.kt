package app.parchment.views.ask

import app.parchment.components.ui.baseContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ask.AskComposer
import app.parchment.components.ask.AskExchange
import app.parchment.components.ask.AskExchangeActions
import app.parchment.components.ask.askThreadList
import app.parchment.components.map.AskReachLayerEffect
import app.parchment.components.sheet.LocalSheetHiddenBottom
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.ask.ASK_FIT_MAX_ZOOM
import app.parchment.lib.ask.askContext
import app.parchment.lib.ask.askFramePoints
import app.parchment.lib.ask.formatResetDay
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.lib.place.getResultPlaceRoute
import app.parchment.lib.search.createSearchResultsRoute
import app.parchment.lib.search.getSearchResultName
import app.parchment.lib.search.intentFilters
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.AskAccess
import app.parchment.types.AskExchange
import app.parchment.types.AskPoint
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.QueryIntent
import app.parchment.views.map.LocalSheetLower
import app.parchment.views.map.LocalSheetRaise
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * `Ask.vue`: the locked states, Home with its saved conversations, a place or spot to ask about, or the conversation, with
 * the cited places and the travel-time area on the map. A view pushed over Ask keeps its question running.
 */
@Composable
fun Ask(route: Route.Ask) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val context = LocalContext.current
    val tr = rememberTranslate()
    val store = container.askStore
    val service = container.askService
    val state by store.state.collectAsStateWithLifecycle()
    val preferences by container.askPreferencesStore.preferences.collectAsStateWithLifecycle()
    val raise = LocalSheetRaise.current
    val lower = LocalSheetLower.current
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(route) { mutableStateOf("") }
    var accessFailed by remember { mutableStateOf(false) }

    val point = remember(route) {
        if (route.placeId != null) null
        else route.lat?.toDoubleOrNull()?.let { lat -> route.lng?.toDoubleOrNull()?.let { AskPoint(lat, it, route.placeName) } }
    }
    val hasSubject = route.placeId != null || point != null
    val isHome = !hasSubject && route.question == null && route.thread == null

    fun where() = askContext(
        canvas.center(),
        preferences.shareLocation,
        lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) },
        container.bookmarksStore.bookmarks.value,
        container.appStore.unitSystem.value.id,
    ) { tr(it, emptyMap()) }

    fun openPlace(place: Place) {
        container.placeStore.seed(place)
        navigator.navigate(getResultPlaceRoute(place, getSearchResultName(place)))
    }

    /** Sending drops the keyboard and the sheet to half, so the map shows what the answer finds. */
    fun sent() {
        draft = ""
        focusManager.clearFocus()
        lower()
    }

    fun followUp(text: String) {
        val question = text.trim()
        if (question.isEmpty() || store.state.value.isRunning) return
        sent()
        service.ask(question, where(), followUp = true)
    }

    LaunchedEffect(route) {
        accessFailed = false
        if (isHome || (hasSubject && route.question == null)) {
            service.cancel()
            store.reset()
            if (hasSubject) {
                service.loadAccess(fresh = true) ?: run { accessFailed = true }
                return@LaunchedEffect
            }
        }
        if (store.state.value.access?.allowed != true) service.loadAccess(fresh = true) ?: run { accessFailed = store.state.value.access == null }
        if (isHome) {
            container.askHistoryStore.load()
            return@LaunchedEffect
        }
        route.thread?.let { id ->
            if (store.state.value.threadId == id) {
                store.state.value.current?.takeIf { it.plan == null }?.trip?.let(service::replan)
                return@LaunchedEffect
            }
            container.askHistoryStore.load()
            container.askHistoryStore.thread(id)?.let { thread ->
                service.cancel()
                store.restore(thread)
                store.state.value.current?.trip?.let(service::replan)
                return@LaunchedEffect
            }
        }
        val question = route.question?.trim()?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        if (store.state.value.access?.allowed != true) return@LaunchedEffect
        val first = store.state.value.exchanges.firstOrNull()
        if (first != null && first.question == question && first.skill == route.skill) return@LaunchedEffect
        service.ask(question, where(), skill = route.skill, placeId = route.placeId, point = point)
    }

    AskMap(state.mapPlaces, state.current?.reach, ::openPlace)
    LaunchedEffect(service) { service.openPlace.collect(::openPlace) }
    // Leaving Ask clears the map; a question still running carries on, and the dashboard reports it (30).
    DisposableEffect(route) {
        store.enter()
        onDispose {
            if (navigator.backStack.any { it is Route.Ask }) return@onDispose
            store.leave()
            val top = navigator.current
            if (store.state.value.exchanges.any { it.trip != null } && top !is Route.Directions && top !is Route.Trip) container.directionsStore.clearTrip()
            if (!store.state.value.isRunning) store.reset()
        }
    }

    val actions = remember(route) {
        AskExchangeActions(
            retry = { exchange: AskExchange ->
                service.ask(exchange.question, where(), followUp = store.state.value.exchanges.size > 1, skill = exchange.skill, placeId = exchange.placeId, point = exchange.point)
            },
            followUp = ::followUp,
            browse = { intent: QueryIntent ->
                intent.category?.let { category ->
                    navigator.navigate(createSearchResultsRoute(categoryId = category.id, categoryName = category.name).copy(filters = intentFilters(intent).mapKeys { (id, _) -> "f.$id" }))
                }
            },
            openPlace = ::openPlace,
            openUrl = { openInAppBrowser(context, it) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("ask.title"))
        val access = state.access
        when {
            access == null -> Box(Modifier.fillMaxWidth().weight(1f).padding(top = 48.dp), contentAlignment = Alignment.TopCenter) {
                if (accessFailed) EmptyState(t("ask.error"), null, action = t("ask.retry") to { scope.launch { accessFailed = service.loadAccess(fresh = true) == null } }) {
                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp))
                } else CircularProgressIndicator()
            }
            access == AskAccess.NotConfigured -> StateArea { EmptyState(t("ask.notConfigured"), null) { LucideIcon("MessageCircleQuestion", 32.dp) } }
            access == AskAccess.TurnedOff -> StateArea {
                EmptyState(t("ask.off.title"), null, action = t("ask.off.action") to { navigator.navigate(Route.AskSettings()) }) {
                    Icon(painterResource(R.drawable.ic_power_settings_new), contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            access is AskAccess.QuotaExceeded -> StateArea {
                Locked(t("ask.quota.title"), t("ask.quota.description", mapOf("date" to formatResetDay(access.resetsAt))))
            }
            access == AskAccess.NotPermitted -> StateArea { Locked(null, t("ask.locked.description")) }
            hasSubject && route.question == null && state.exchanges.isEmpty() -> {
                LaunchedEffect(route) { focus.requestFocus() }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    (route.placeName ?: point?.name)?.let { name ->
                        Text(t("ask.aboutPlace.title", mapOf("name" to name)), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                Composer(draft, { draft = it }, t("ask.aboutPlace.placeholder"), false, focus, raise, onSend = {
                    val question = draft.trim()
                    sent()
                    service.ask(question, where(), placeId = route.placeId, point = point)
                }, onStop = {})
            }
            isHome && state.exchanges.isEmpty() -> {
                Home(Modifier.weight(1f))
                Composer(draft, { draft = it }, t("ask.placeholder"), false, focus, raise, onSend = {
                    val question = draft.trim()
                    draft = ""
                    focusManager.clearFocus()
                    navigator.navigate(Route.Ask(question = question))
                }, onStop = {})
            }
            else -> {
                Conversation(state.exchanges, actions, Modifier.weight(1f))
                Composer(draft, { draft = it }, t("ask.followUp"), state.isRunning, focus, raise, onSend = { followUp(draft) }, onStop = {
                    service.cancel()
                    store.removeRunning()?.let { draft = it }
                })
            }
        }
    }
}

/** The cited places through the search results layer, as search draws them, and the reach under them, framed. */
@Composable
private fun AskMap(places: List<Place>, reach: app.parchment.types.IsochroneGeometry?, openPlace: (Place) -> Unit) {
    val container = LocalAppContainer.current
    val canvas = LocalMapCanvasState.current
    DisposableEffect(canvas) {
        container.askStore.isOnMap.value = true
        canvas.onSearchResultTap = { id -> container.askStore.state.value.mapPlaces.firstOrNull { it.id == id }?.let(openPlace) }
        onDispose {
            container.askStore.isOnMap.value = false
            canvas.searchResults = null
            canvas.onSearchResultTap = null
        }
    }
    LaunchedEffect(places) { canvas.searchResults = places.takeIf { it.isNotEmpty() } }
    LaunchedEffect(places, reach) {
        boundsOfPoints(askFramePoints(places, reach))?.let { canvas.fitBounds(it, ASK_FIT_MAX_ZOOM) }
    }
    AskReachLayerEffect(canvas, reach, MaterialTheme.colorScheme.primary)
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.StateArea(content: @Composable () -> Unit) {
    // Near the top, so it shows with the sheet at half.
    Box(Modifier.fillMaxWidth().weight(1f).padding(top = 24.dp), contentAlignment = Alignment.TopCenter) { content() }
}

/** Not permitted, or past the month's questions: Connect OpenRouter where the app can, and Paste a key. */
@Composable
private fun Locked(title: String?, description: String) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LucideIcon("MessageCircleQuestion", 32.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        title?.let { Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (container.openRouterConnect.isOffered(server)) Button(onClick = { navigator.navigate(Route.ConnectOpenRouter()) }) { Text(t("ask.connect.action")) }
            FilledTonalButton(onClick = { navigator.navigate(Route.Integrations(focus = "openrouter")) }) { Text(t("ask.locked.addKey")) }
        }
    }
}

@Composable
private fun Home(modifier: Modifier) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val threads by container.askHistoryStore.entries.collectAsStateWithLifecycle()
    val loaded by container.askHistoryStore.loaded.collectAsStateWithLifecycle()
    val preferences by container.askPreferencesStore.preferences.collectAsStateWithLifecycle()
    Box(modifier.fillMaxWidth()) {
        when {
            threads.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp)) {
                askThreadList(
                    threads,
                    now = System.currentTimeMillis(),
                    onOpen = { navigator.navigate(Route.Ask(thread = it.id)) },
                    onRemove = { container.askHistoryStore.remove(it.id) },
                )
            }
            !loaded -> Unit
            preferences.saveHistory -> Box(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
                EmptyState(t("ask.history.empty"), null) { LucideIcon("MessagesSquare", 32.dp) }
            }
            else -> Box(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
                EmptyState(t("ask.history.off.title"), null, action = t("ask.history.off.action") to { navigator.navigate(Route.AskSettings()) }) {
                    LucideIcon("History", 32.dp)
                }
            }
        }
    }
}

/** The exchanges, a new question scrolled to the top and followed as it grows unless the user scrolls away. */
@Composable
private fun Conversation(exchanges: List<AskExchange>, actions: AskExchangeActions, modifier: Modifier) {
    val list = rememberLazyListState()
    val latest = exchanges.lastOrNull()
    LaunchedEffect(exchanges.size) { if (exchanges.isNotEmpty()) list.animateScrollToItem(exchanges.lastIndex) }
    LazyColumn(
        modifier.fillMaxWidth(),
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        itemsIndexed(exchanges, key = { _, it -> it.id }) { _, exchange ->
            AskExchange(exchange, isLatest = exchange.id == latest?.id, actions = actions)
        }
    }
}

/** The composer pinned to what shows of the sheet, above the keyboard; focusing it raises the sheet. */
@Composable
private fun Composer(
    text: String,
    onText: (String) -> Unit,
    placeholder: String,
    isRunning: Boolean,
    focus: FocusRequester,
    raise: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val hidden = LocalSheetHiddenBottom.current
    // The sheet's own colour under the field, so the conversation never shows beneath it.
    Box(
        Modifier
            .offset { IntOffset(0, -hidden().roundToInt()) }
            .background(MaterialTheme.colorScheme.baseContainer)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        AskComposer(text, onText, placeholder, isRunning, onSend, onStop, focus = focus, onFocused = raise)
    }
}
