package app.parchment.components.guidance

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.guidance.panels.GuidancePanelHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.AUTO_PICK_SECONDS
import app.parchment.lib.guidance.DockNeed
import app.parchment.lib.guidance.DockRisk
import app.parchment.lib.guidance.StationOption
import app.parchment.lib.guidance.StationSwitch
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.guidance.DockWatchSession
import app.parchment.stores.guidance.DockWatchState
import kotlinx.coroutines.launch

/** The basemap files bike share stations under this category, which colours their icon. */
private const val STATION_CATEGORY = "sport_and_leisure"
private const val STATION_ICON = "bicycle-share"

/** "Bank St may be full when you arrive", once the station is at risk. */
private fun dockWarning(state: DockWatchState, t: Translate): String? {
    val need = state.watched?.need ?: return null
    if (state.risk == DockRisk.Ok) return null
    val kind = if (state.risk == DockRisk.Gone) "gone" else "atRisk"
    return t("guidance.docks.$kind.${need.id}", mapOf("station" to state.stationName))
}

/** "4 docks" or "2 bikes". */
private fun dockCount(need: DockNeed, n: Int, t: Translate): String =
    t.plural(if (need == DockNeed.Dock) "guidance.docks.docks" else "guidance.docks.bikes", n, mapOf("n" to n.toString()))

/**
 * The web's `DockWatchCard`, under the banner: the station the ride depends on and its count, or a warning when it may
 * run out with Switch to the nearest other station and Keep.
 */
@Composable
fun DockWatchCard(state: DockWatchState, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val need = state.watched?.need ?: return
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val warning = dockWarning(state, t)
    ElevatedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LucideIcon("Bike", 20.dp, tint = if (warning != null) colors.tertiary else colors.onSurfaceVariant)
                Text(
                    warning ?: state.stationName,
                    style = if (warning != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                    color = if (warning != null) colors.tertiary else colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val station = state.station
                if (warning == null && station != null) Text(
                    dockCount(need, station.available(need), t),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
            }
            val alternative = state.alternative
            if (warning != null && alternative != null && !state.dismissed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAccept, enabled = !state.switching, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(t("guidance.docks.switchTo", mapOf("station" to alternative.name)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.docks.keep")) }
                }
            }
        }
    }
}

/**
 * The web's `DockPanel`: other stations, shortest walk first. Opened because the station ran out, it takes the best
 * after a countdown unless the list is touched.
 */
@Composable
fun DockPanel(watch: DockWatchSession, onBack: () -> Unit, onDone: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val state by watch.state.collectAsStateWithLifecycle()
    val prefs by container.navigationPreferencesStore.guidance.collectAsStateWithLifecycle()
    val need = state.watched?.need ?: DockNeed.Dock
    var auto by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.pickRequested) {
        if (!state.pickRequested) return@LaunchedEffect
        auto = true
        touched = false
        watch.pickHandled()
    }
    LaunchedEffect(Unit) { if (watch.options().isEmpty()) watch.loadAlternatives() }
    LaunchedEffect(state.watched == null) { if (state.watched == null) onDone() }

    val options = remember(state) { watch.options(state) }
    val best = options.firstOrNull()
    val counting = auto && prefs.autoSwitchDocks && !touched && best != null && picking == null

    fun pick(option: StationOption) {
        if (picking != null) return
        picking = option.id
        scope.launch {
            val switched = watch.pick(StationSwitch(option.name, option.location))
            picking = null
            if (switched) onDone() else container.historyStore.show(t("guidance.docks.failed"))
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        GuidancePanelHeader(t("guidance.docks.pick.${need.id}"), onBack)
        dockWarning(state, t)?.let {
            Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        }
        PickList(
            items = options.map { PickItem(it.id, it.name, dockCount(need, it.available, t), STATION_ICON, STATION_CATEGORY, it.walkSeconds) },
            loading = state.loadingAlternatives && options.isEmpty(),
            busy = picking,
            empty = t("guidance.docks.none.${need.id}"),
            onPick = { item ->
                touched = true
                options.firstOrNull { it.id == item.id }?.let(::pick)
            },
            onTouch = { touched = true },
        )
        if (auto && best != null) AutoPickButton(
            label = t("guidance.docks.goTo", mapOf("station" to best.name)),
            seconds = AUTO_PICK_SECONDS,
            running = counting,
            enabled = picking == null,
            onFire = { pick(best) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
    }
}
