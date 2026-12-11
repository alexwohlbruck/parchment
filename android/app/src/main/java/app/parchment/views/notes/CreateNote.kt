package app.parchment.views.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.osm.OsmConnectPrompt
import app.parchment.components.osm.rememberOsmConnected
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.lib.map.coordinatesLabel
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.views.map.LocalSheetRaise
import kotlinx.coroutines.launch

/** `CreateNote.vue`: a note for mappers at the point under the centre pin, sent as the user's OpenStreetMap account. */
@Composable
fun CreateNote(route: Route.NoteCreate) {
    val container = LocalAppContainer.current
    val raise = LocalSheetRaise.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    val connected = rememberOsmConnected()
    val pin by container.centrePinStore.pin.collectAsStateWithLifecycle()
    val start = route.lat?.let { lat -> route.lng?.let { Coordinates(lat, it) } }
    val point = pin?.takeIf { it.owner == route }?.point ?: start
    var text by rememberSaveable(route) { mutableStateOf(route.text.orEmpty()) }
    var sending by remember { mutableStateOf(false) }

    DisposableEffect(route) {
        start?.let { container.centrePinStore.show(route, it) }
        onDispose { container.centrePinStore.hide(route) }
    }
    LaunchedEffect(route, map.isStyleLoaded) { if (map.isStyleLoaded) start?.let { map.flyTo(it, PIN_ZOOM) } }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("notes.createNote"))
        if (!connected) return@Column OsmConnectPrompt()
        Column(Modifier.onFocusChanged { if (it.hasFocus) raise() }.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NoteHeadIcon(closed = false)
                point?.let { Text(coordinatesLabel(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(t("notes.createDescription"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                text, { text = it },
                Modifier.fillMaxWidth(),
                placeholder = { Text(t("notes.createPlaceholder")) },
                minLines = 4, maxLines = 20,
                shape = RoundedCornerShape(16.dp),
            )
            Button(
                onClick = {
                    val at = point ?: return@Button
                    sending = true
                    scope.launch {
                        try {
                            val note = container.notesService.create(at.lat, at.lng, text.trim(), route.place)
                            container.historyStore.show(translate("notes.noteCreated"))
                            navigator.replace(Route.Note(note.id.toString()))
                        } catch (e: java.io.IOException) {
                            container.historyStore.error(translate("notes.createError"))
                        } finally {
                            sending = false
                        }
                    }
                },
                enabled = text.isNotBlank() && !sending && point != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    LucideIcon("Send", 18.dp)
                    Text(t("notes.submitNote"), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** Close enough to place a point on a building. */
internal const val PIN_ZOOM = 18.0
