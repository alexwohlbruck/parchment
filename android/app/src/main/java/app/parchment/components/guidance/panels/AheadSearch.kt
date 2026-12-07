package app.parchment.components.guidance.panels

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.AheadCategory
import app.parchment.lib.guidance.aheadCategoriesFor
import app.parchment.lib.guidance.aheadDetail
import app.parchment.lib.guidance.routeAhead
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.lib.search.getSearchResultName
import app.parchment.services.guidance.AheadResult
import app.parchment.stores.place.colorFor
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Coordinates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val CATEGORY_ICONS = mapOf(
    AheadCategory.Fuel to "Fuel",
    AheadCategory.Charging to "Zap",
    AheadCategory.Coffee to "Coffee",
    AheadCategory.Food to "Utensils",
    AheadCategory.Restrooms to "Toilet",
    AheadCategory.Parking to "SquareParking",
    AheadCategory.Water to "Droplet",
    AheadCategory.BikeRepair to "Wrench",
)

private enum class Phase { Idle, Loading, Done, Failed }

/**
 * `AheadSearch.vue`: a query or a category, then the places on the route still ahead with how far on they are and
 * the detour, drawn on the map too. Adding one, from its row or its badge, reroutes through it.
 */
@Composable
fun AheadSearch(store: GuidanceStore, travelMode: String, metric: Boolean, onFound: (List<Coordinates>) -> Unit, onRelease: () -> Unit, onBack: () -> Unit, onDone: () -> Unit) {
    val t = rememberTranslate()
    val roaming = store.state.collectAsStateWithLifecycle().value.roam != null
    val search = LocalAppContainer.current.routeSearchService
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val query = rememberTextFieldState()
    var active by remember { mutableStateOf<AheadCategory?>(null) }
    var results by remember { mutableStateOf<List<AheadResult>>(emptyList()) }
    var phase by remember { mutableStateOf(Phase.Idle) }
    var adding by remember { mutableStateOf<String?>(null) }
    var addFailed by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose(onRelease) }

    fun run(text: String? = null, categories: List<String>? = null) {
        val state = store.state.value
        val route = state.route ?: return
        job?.cancel()
        phase = Phase.Loading
        job = scope.launch {
            try {
                val found = search.ahead(routeAhead(route, state.progress?.puck?.s ?: 0.0), travelMode, text, categories)
                results = found
                phase = Phase.Done
                val points = found.mapNotNull { it.place.geometry?.value?.center }
                if (points.isNotEmpty()) onFound(points)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                results = emptyList()
                phase = Phase.Failed
            }
        }
    }

    fun add(result: AheadResult) {
        val location = result.place.geometry?.value?.center ?: return
        if (adding != null) return
        adding = result.place.id
        addFailed = false
        scope.launch {
            val stop = AddedStop(getSearchResultName(result.place), location)
            val added = if (roaming) store.roaming.headTo(stop, result.place.id) else store.stops.addStop(stop)
            adding = null
            if (added) onDone() else addFailed = true
        }
    }

    fun submit(focusManager: FocusManager) {
        val text = query.text.toString().trim()
        if (text.isEmpty()) return
        focusManager.clearFocus()
        active = null
        run(text = text)
    }

    GuidanceResultMarkers(results.map { it.place }) { id -> results.firstOrNull { it.place.id == id }?.let(::add) }

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        GuidancePanelHeader(t(if (roaming) "guidance.free.ahead.title" else "guidance.ahead.title"), onBack)
        QueryField(query, t(if (roaming) "guidance.free.ahead.placeholder" else "guidance.ahead.placeholder"), onSubmit = { submit(focus) }, onClear = { query.clearText() })
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            aheadCategoriesFor(travelMode).forEach { category ->
                FilterChip(
                    selected = active == category,
                    onClick = {
                        active = category
                        query.clearText()
                        focus.clearFocus()
                        run(categories = category.presetIds)
                    },
                    label = { Text(t("guidance.ahead.categories.${category.key}")) },
                    leadingIcon = { LucideIcon(CATEGORY_ICONS.getValue(category), 18.dp) },
                )
            }
        }
        if (addFailed) PanelError(t("guidance.ahead.addFailed"))
        when (phase) {
            Phase.Idle -> Unit
            Phase.Loading -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            Phase.Failed -> PanelMessage("TriangleAlert", t("guidance.ahead.failed"))
            Phase.Done -> if (results.isEmpty()) PanelMessage("Search", t(if (roaming) "guidance.free.ahead.empty" else "guidance.ahead.empty")) else LazyColumn(Modifier.heightIn(max = panelListHeight())) {
                items(results, key = { it.place.id }) { result -> AheadRow(result, metric, adding, t(if (roaming) "guidance.free.go" else "guidance.ahead.add"), onAdd = { add(result) }) }
            }
        }
    }
}

@Composable
private fun QueryField(query: TextFieldState, placeholder: String, onSubmit: () -> Unit, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(48.dp)) {
        BasicTextField(
            state = query,
            textStyle = style,
            cursorBrush = SolidColor(colors.primary),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { onSubmit() },
            modifier = Modifier.fillMaxSize(),
            decorator = { field ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 12.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.text.isEmpty()) Text(placeholder, style = style, color = colors.onSurfaceVariant, maxLines = 1)
                        field()
                    }
                    if (query.text.isNotEmpty()) {
                        IconButton(onClick = onClear) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = rememberTranslate()("guidance.menu.close"), tint = colors.onSurfaceVariant)
                        }
                    } else {
                        Spacer(Modifier.width(16.dp))
                    }
                }
            },
        )
    }
}

@Composable
private fun AheadRow(result: AheadResult, metric: Boolean, adding: String?, action: String, onAdd: () -> Unit) {
    val t = rememberTranslate()
    val place = result.place
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = adding == null, onClick = onAdd).padding(start = 24.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ItemIcon(
            icon = getSearchResultIconName(place),
            iconPack = if (getSearchResultIconPack(place) == "maki") IconPack.Maki else IconPack.Lucide,
            customColor = palette.colorFor(getSearchResultCategory(place), LocalDarkTheme.current),
            size = ItemIconSize.Sm,
            shape = ItemIconShape.Circle,
        )
        Column(Modifier.weight(1f)) {
            Text(getSearchResultName(place), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                aheadDetail(result.alongDistance, result.detourSeconds, metric, t),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        OutlinedButton(onClick = onAdd, enabled = adding == null, modifier = Modifier.heightIn(min = 36.dp)) {
            if (adding == place.id) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(action)
        }
    }
}
