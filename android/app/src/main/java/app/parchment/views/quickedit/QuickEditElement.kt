package app.parchment.views.quickedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.AppContainer
import app.parchment.LocalAppContainer
import app.parchment.components.osm.OsmConnectPrompt
import app.parchment.components.osm.rememberOsmConnected
import app.parchment.components.quickedit.ClosedForm
import app.parchment.components.quickedit.PresetPicker
import app.parchment.components.quickedit.QuickEditForm
import app.parchment.components.quickedit.QuickEditHeader
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.lib.quickedit.TagEdits
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.BrandChoice
import app.parchment.types.Coordinates
import app.parchment.types.EditablePreset
import app.parchment.types.OsmLiveElement
import app.parchment.types.OsmServerConfig
import app.parchment.types.PresetSummary
import app.parchment.types.SubmitEditElement
import app.parchment.types.SubmitEditInput
import app.parchment.types.SubmitEditResult
import app.parchment.views.map.LocalSheetRaise
import app.parchment.views.notes.PIN_ZOOM
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

private enum class Mode { Form, Type, Closed }

/** `QuickEditElement.vue`: an OpenStreetMap element's tags as a form, with Change type, Mark as closed and every tag. */
@Composable
fun QuickEditElement(route: Route.QuickEditElement) {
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
    val id = route.id.toLong()

    var loading by remember(route) { mutableStateOf(true) }
    var loadError by remember(route) { mutableStateOf<String?>(null) }
    var element by remember(route) { mutableStateOf<OsmLiveElement?>(null) }
    var preset by remember(route) { mutableStateOf<EditablePreset?>(null) }
    var tags by remember(route) { mutableStateOf(emptyMap<String, String>()) }
    var pending by remember(route) { mutableStateOf(false) }
    val launchClosed = "closed" in app.parchment.router.LocalLaunchOptions.current.osmExpand
    var mode by remember(route) { mutableStateOf(if (launchClosed) Mode.Closed else Mode.Form) }
    var submitting by remember { mutableStateOf(false) }
    var brandLogo by remember(route) { mutableStateOf<String?>(null) }
    var config by remember { mutableStateOf<OsmServerConfig?>(null) }

    val origin = element?.let { e -> e.lat?.let { lat -> e.lon?.let { Coordinates(lat, it) } } }
    val name = tags["name"]?.takeIf { it.isNotEmpty() } ?: preset?.name ?: "${route.type}/${route.id}"

    LaunchedEffect(route, connected) {
        if (!connected) return@LaunchedEffect run { loading = false }
        loading = true
        config = container.osmAccount.serverConfig()
        try {
            val response = service.element(route.type, id)
            element = response.element
            preset = response.preset
            tags = response.element.tags
            service.pendingEdit(route.type, id)?.let { pending = true; tags = tags + it.tags }
            route.place?.let { placeId ->
                val unmapped = service.webPlace(placeId)?.unmapped as? JsonObject
                val replaces = unmapped?.get("replaces") as? JsonObject
                if (replaces != null && (replaces["type"] as? JsonPrimitive)?.contentOrNull == route.type && (replaces["id"] as? JsonPrimitive)?.longOrNull == id) {
                    tags = unmappedTags(unmapped)
                    (unmapped["presetId"] as? JsonPrimitive)?.contentOrNull?.let { presetId ->
                        runCatching { service.preset(presetId) }.getOrNull()?.let { next ->
                            tags = TagEdits.retag(tags, preset?.summary, next.summary)
                            preset = next
                        }
                    }
                }
            }
            val e = response.element
            e.lat?.let { lat -> e.lon?.let { container.centrePinStore.show(route, Coordinates(lat, it)) } }
        } catch (e: ApiException) {
            val placeId = route.place
            if ((e.status == 404 || e.status == 410) && placeId != null) {
                service.webPlace(placeId)?.geometry?.value?.center?.let { center ->
                    navigator.replace(Route.QuickEditNew(center.lat, center.lng, placeId))
                }
            } else {
                loadError = e.serverMessage ?: translate("quickEdit.loadError")
            }
        } catch (e: java.io.IOException) {
            loadError = translate("quickEdit.loadError")
        } finally {
            loading = false
        }
    }
    DisposableEffect(route) { onDispose { container.centrePinStore.hide(route) } }
    LaunchedEffect(origin, map.isStyleLoaded) { if (map.isStyleLoaded) origin?.let { map.flyTo(it, PIN_ZOOM) } }

    fun choose(summary: PresetSummary, brand: app.parchment.types.NsiBrand?) {
        scope.launch {
            val next = runCatching { service.preset(summary.id) }.getOrNull() ?: return@launch
            tags = TagEdits.retag(tags, preset?.summary, next.summary) + brand?.tags.orEmpty()
            brand?.let { brandLogo = it.logoUrl }
            preset = next
            mode = Mode.Form
        }
    }

    fun submit(next: Map<String, String>, comment: String) {
        val current = element ?: return
        val moved = pin?.takeIf { it.owner == route }?.point?.takeIf { p -> origin != null && (abs(p.lat - origin.lat) > 1e-7 || abs(p.lng - origin.lng) > 1e-7) }
        submitting = true
        scope.launch {
            try {
                val result = service.submit(
                    SubmitEditInput(comment, "modify", SubmitEditElement(current.type, current.id, current.version, moved?.lat, moved?.lng, next), route.place),
                )
                announce(container, translate, config, result) { openInAppBrowser(context, it) }
                navigator.back()
            } catch (e: ApiException) {
                if (e.status == 409) {
                    container.historyStore.error(translate("quickEdit.conflictError"))
                    mode = Mode.Form
                    runCatching { service.element(route.type, id) }.getOrNull()?.let { element = it.element; tags = it.element.tags }
                } else {
                    container.historyStore.error(e.serverMessage ?: translate("quickEdit.submitError"))
                }
            } catch (e: java.io.IOException) {
                container.historyStore.error(translate("quickEdit.submitError"))
            } finally {
                submitting = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("quickEdit.editPlace"))
        when {
            !connected -> OsmConnectPrompt()
            loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            loadError != null -> Column(Modifier.padding(16.dp)) {
                Text(t("quickEdit.loadErrorTitle"), style = MaterialTheme.typography.titleMedium)
                Text(loadError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> element?.let { current ->
                Column(Modifier.onFocusChanged { if (it.hasFocus) raise() }.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickEditHeader(name, preset?.summary, brandLogo.takeIf { tags["brand:wikidata"] != null }) {
                        Text(t("quickEdit.editingElement", mapOf("element" to "${current.type} ${current.id}")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton({ mode = if (mode == Mode.Type) Mode.Form else Mode.Type }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                                Text(t(if (mode == Mode.Type) "general.cancel" else "quickEdit.changeType"))
                            }
                            if (TagEdits.isBusiness(tags) && mode != Mode.Type) {
                                TextButton({ mode = if (mode == Mode.Closed) Mode.Form else Mode.Closed }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                    Text(t(if (mode == Mode.Closed) "general.cancel" else "quickEdit.closed.action"))
                                }
                            }
                        }
                    }
                    when (mode) {
                        Mode.Type -> PresetPicker(if (current.type == "node") "point" else null, { choose(it, null) }, { choice: BrandChoice -> choose(choice.preset, choice.brand) })
                        Mode.Closed -> {
                            val closed = TagEdits.markClosed(tags, TagEdits.today())
                            ClosedForm(name, tags, closed, config?.sandboxHost, submitting, replaced = { mode = Mode.Type }) { comment ->
                                submit(closed, comment.ifEmpty { translate("quickEdit.closed.defaultComment", mapOf("name" to name)) })
                            }
                        }
                        Mode.Form -> {
                            if (pending) Notice("Clock", t("quickEdit.pendingNotice"))
                            if (current.type == "node") {
                                Text(t("quickEdit.dragHint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Notice("Info", t("quickEdit.geometryNotice"))
                            }
                            QuickEditForm(preset, tags, pin?.takeIf { it.owner == route }?.point ?: origin, config?.sandboxHost, t("quickEdit.submitEdit"), submitting, { k, v -> tags = if (v == null) tags - k else tags + (k to v) }, { brandLogo = it.logoUrl }) { comment ->
                                submit(tags, comment.ifEmpty { translate("quickEdit.defaultEditComment", mapOf("name" to name)) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A muted box with an icon, as the web's pending and geometry notices. */
@Composable
internal fun Notice(icon: String, text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LucideIcon(icon, 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun unmappedTags(unmapped: JsonObject): Map<String, String> =
    (unmapped["tags"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()

/** Saved, with View opening the changeset it made. */
internal fun announce(container: AppContainer, translate: Translate, config: OsmServerConfig?, result: SubmitEditResult, open: (String) -> Unit) {
    val url = config?.let { "${it.serverUrl}/changeset/${result.changesetId}" }
    if (url == null) {
        container.historyStore.show(translate("quickEdit.submitted"))
    } else {
        container.historyStore.show(translate("quickEdit.submitted"), app.parchment.stores.NoticeAction(translate("quickEdit.viewChangeset")) { open(url) })
    }
}
