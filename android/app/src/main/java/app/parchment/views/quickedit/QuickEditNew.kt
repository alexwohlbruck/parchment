package app.parchment.views.quickedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.osm.OsmConnectPrompt
import app.parchment.components.osm.rememberOsmConnected
import app.parchment.components.quickedit.DuplicateList
import app.parchment.components.quickedit.PresetPicker
import app.parchment.components.quickedit.QuickEditForm
import app.parchment.components.quickedit.QuickEditHeader
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.lib.map.coordinatesLabel
import app.parchment.lib.quickedit.TagEdits
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.router.osmExpandValue
import app.parchment.types.Coordinates
import app.parchment.types.DuplicateCandidate
import app.parchment.types.EditablePreset
import app.parchment.types.NsiBrand
import app.parchment.types.OsmServerConfig
import app.parchment.types.PresetSummary
import app.parchment.types.SubmitEditElement
import app.parchment.types.SubmitEditInput
import app.parchment.views.map.LocalSheetRaise
import app.parchment.views.notes.PIN_ZOOM
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** `QuickEditNew.vue`: a new place at the point under the centre pin: its type, then places like it nearby, then its details. */
@Composable
fun QuickEditNew(route: Route.QuickEditNew) {
    val container = LocalAppContainer.current
    val raise = LocalSheetRaise.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val context = LocalContext.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    val connected = rememberOsmConnected()
    val service = container.quickEditService
    val pin by container.centrePinStore.pin.collectAsStateWithLifecycle()
    val start = route.lat?.let { lat -> route.lng?.let { Coordinates(lat, it) } }
    val point = pin?.takeIf { it.owner == route }?.point ?: start

    var preset by remember(route) { mutableStateOf<EditablePreset?>(null) }
    var tags by remember(route) { mutableStateOf(emptyMap<String, String>()) }
    var draft by remember(route) { mutableStateOf(emptyMap<String, String>()) }
    var duplicates by remember(route) { mutableStateOf(emptyList<DuplicateCandidate>()) }
    var brandLogo by remember(route) { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var config by remember { mutableStateOf<OsmServerConfig?>(null) }

    fun choose(summary: PresetSummary, brand: NsiBrand?) {
        scope.launch {
            val next = runCatching { service.preset(summary.id) }.getOrNull() ?: return@launch
            preset = next
            tags = TagEdits.retag(draft, null, next.summary) + brand?.tags.orEmpty()
            brand?.let { brandLogo = it.logoUrl }
            val at = container.centrePinStore.point(route, start) ?: return@launch
            duplicates = service.duplicates(at.lat, at.lng, next.id)
        }
    }

    DisposableEffect(route) {
        start?.let { container.centrePinStore.show(route, it) }
        onDispose { container.centrePinStore.hide(route) }
    }
    LaunchedEffect(route, map.isStyleLoaded) { if (map.isStyleLoaded) start?.let { map.flyTo(it, PIN_ZOOM) } }
    val launchPreset = app.parchment.router.LocalLaunchOptions.current.osmExpandValue("preset")
    LaunchedEffect(route) {
        config = container.osmAccount.serverConfig()
        launchPreset?.let { choose(PresetSummary(it), null) }
        val placeId = route.place ?: return@LaunchedEffect
        val unmapped = service.webPlace(placeId)?.unmapped as? JsonObject ?: return@LaunchedEffect
        draft = unmappedTags(unmapped)
        (unmapped["presetId"] as? JsonPrimitive)?.contentOrNull?.let { choose(PresetSummary(it), null) }
    }

    val current = preset
    val title = tags["name"]?.takeIf { tags["brand:wikidata"] != null && it.isNotEmpty() } ?: current?.name ?: t("quickEdit.addTitle")
    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("quickEdit.addTitle"))
        if (!connected) return@Column OsmConnectPrompt()
        Column(Modifier.onFocusChanged { if (it.hasFocus) raise() }.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickEditHeader(title, current?.summary, brandLogo.takeIf { tags["brand:wikidata"] != null }) {
                if (current != null) {
                    TextButton({ preset = null }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(t("quickEdit.changeType")) }
                } else {
                    point?.let { Text(coordinatesLabel(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (current == null) {
                Text(t("quickEdit.addDescription"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PresetPicker("point", { choose(it, null) }, { choose(it.preset, it.brand) })
                return@Column
            }
            if (duplicates.isNotEmpty()) {
                DuplicateList(duplicates) { candidate ->
                    val (type, id) = candidate.osm.split("/").takeIf { it.size == 2 } ?: return@DuplicateList
                    navigator.replace(Route.QuickEditElement(type, id))
                }
            }
            QuickEditForm(current, tags, point, config?.sandboxHost, t("quickEdit.submitAdd"), submitting, { k, v -> tags = if (v == null) tags - k else tags + (k to v) }, { brandLogo = it.logoUrl }) { comment ->
                val at = point ?: return@QuickEditForm
                submitting = true
                scope.launch {
                    try {
                        val result = service.submit(
                            SubmitEditInput(
                                comment.ifEmpty { translate("quickEdit.defaultAddComment", mapOf("name" to (tags["name"]?.takeIf { it.isNotEmpty() } ?: current.name))) },
                                "create",
                                SubmitEditElement("node", lat = at.lat, lon = at.lng, tags = tags),
                                route.place,
                            ),
                        )
                        announce(container, translate, config, result) { openInAppBrowser(context, it) }
                        navigator.replace(Route.Map)
                    } catch (e: ApiException) {
                        container.historyStore.error(e.serverMessage ?: translate("quickEdit.submitError"))
                    } catch (e: java.io.IOException) {
                        container.historyStore.error(translate("quickEdit.submitError"))
                    } finally {
                        submitting = false
                    }
                }
            }
        }
    }
}
