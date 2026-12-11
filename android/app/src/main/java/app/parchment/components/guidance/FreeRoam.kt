package app.parchment.components.guidance

import app.parchment.components.guidance.panels.GuidanceMenuRow
import app.parchment.components.guidance.panels.GuidancePanelHeader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.directions.SuggestionRow
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationLong
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.stores.guidance.Roam
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SEARCH_DEBOUNCE_MS = 200L
private val PLACE_TYPES = setOf("place", "bookmark", "transit_stop")

/** Directions' way into free roam, while From is the current location and nothing else is set. */
@Composable
fun FreeRoamButton(mode: FreeMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 40.dp)) {
        LucideIcon(getModeIcon(mode.id), 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(t("guidance.free.withoutDestination.${mode.id}"))
    }
}

/** The sheet's peek while roaming (`FreeRoamSummary`): the mode large, time and distance so far, Where to? and End. */
@Composable
fun FreeRoamSummary(roam: Roam, waiting: Boolean, metric: Boolean, onWhereTo: () -> Unit, onEnd: () -> Unit, onExpand: () -> Unit) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1_000)
            value = System.currentTimeMillis()
        }
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                t("guidance.free.title.${roam.mode.id}"),
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.primary,
                maxLines = 1,
            )
            val detail = if (waiting) t("guidance.waitingForLocation") else {
                val elapsed = formatDurationLong(((now - roam.startedAt) / 1000.0).coerceAtLeast(0.0), t("directions.duration.hoursLong"), t("directions.duration.minutes"))
                val distance = bannerDistance(roam.travelledMeters, metric)
                "$elapsed · ${distance.value} ${t("guidance.units.${distance.unit.id}")}"
            }
            Text(detail, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant, maxLines = 1)
        }
        val whereTo = t("guidance.free.whereTo")
        FilledTonalIconButton(onClick = onWhereTo, modifier = Modifier.size(48.dp).semantics { contentDescription = whereTo }) { LucideIcon("Search", 22.dp) }
        Spacer(Modifier.width(8.dp))
        val exit = t("guidance.exit")
        FilledTonalButton(onClick = onEnd, modifier = Modifier.semantics { contentDescription = exit }) { Text(t("guidance.exitShort")) }
    }
}

/** The menu's free roam rows: Destination, Along the way and the travel mode. */
@Composable
fun FreeRoamMenuRows(mode: FreeMode, onDestination: () -> Unit, onAlongTheWay: () -> Unit, onMode: (FreeMode) -> Unit) {
    val t = rememberTranslate()
    GuidanceMenuRow("MapPin", t("guidance.menu.destination"), onDestination)
    GuidanceMenuRow("Search", t("guidance.menu.alongTheWay"), onAlongTheWay)
    Choice(t("guidance.free.mode"), FreeMode.entries, mode, { t("guidance.free.start.${it.id}") }, onMode)
}

/** Where to? while roaming (`DestinationSearch`): places as they're typed, and a tap starts guidance there. */
@Composable
fun DestinationSearch(store: GuidanceStore, onBack: () -> Unit, onDone: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AutocompleteResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var going by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        val text = query.trim()
        if (text.isEmpty()) {
            results = emptyList()
            loading = false
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        val state = store.state.value
        val near = state.progress?.puck?.position ?: state.route?.points?.firstOrNull() ?: return@LaunchedEffect
        loading = true
        val found = try {
            container.searchService.autocomplete(text, near).results
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        results = found.filter { it.type in PLACE_TYPES && it.lat != null && it.lng != null }
        loading = false
    }

    fun go(result: AutocompleteResult) {
        val lat = result.lat ?: return
        val lng = result.lng ?: return
        if (going != null) return
        going = result.id
        keyboard?.hide()
        scope.launch {
            val started = store.roaming.headTo(AddedStop(result.title, Coordinates(lat, lng)), placeId = result.id.takeIf { result.type == "place" })
            going = null
            if (started) onDone() else container.historyStore.show(t("guidance.free.goFailed"))
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        GuidancePanelHeader(t("guidance.free.whereTo"), onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(t("guidance.free.searchPlaceholder")) },
            leadingIcon = { LucideIcon("Search", 20.dp) },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
        )
        when {
            loading && results.isEmpty() -> Box(Modifier.fillMaxWidth().heightIn(min = 96.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            !loading && results.isEmpty() && query.isNotBlank() -> Text(
                t("guidance.free.empty"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            )
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 336.dp).padding(top = 8.dp)) {
                items(results, key = { "${it.type}-${it.id}" }) { result ->
                    SuggestionRow(
                        title = result.title,
                        description = result.description,
                        icon = result.icon ?: "MapPin",
                        iconPack = if (result.iconPack == "maki") IconPack.Maki else IconPack.Lucide,
                        category = result.iconCategory ?: "default",
                        onClick = { go(result) },
                        enabled = going == null,
                    ) {
                        if (going == result.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(t("guidance.free.go"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
