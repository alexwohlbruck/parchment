package app.parchment.views.notes

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.baseContainer
import app.parchment.components.moderation.ContentActionsMenu
import app.parchment.lib.moderation.AuthorKey
import app.parchment.lib.moderation.ReportTarget
import app.parchment.components.ui.PositiveColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapSelection
import app.parchment.components.map.markers.NoteDisc
import app.parchment.components.map.markers.NoteResolvedBadge
import app.parchment.components.notes.NoteCommentRow
import app.parchment.components.osm.OsmConnectButton
import app.parchment.components.osm.rememberOsmConnected
import app.parchment.components.sheet.LocalSheetHiddenBottom
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.types.OsmNote
import app.parchment.views.map.LocalSheetRaise
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val NOTE_ZOOM = 17.0

private enum class NoteAction(val success: String, val failure: String) {
    Comment("notes.commentAdded", "notes.commentError"),
    Close("notes.noteClosed", "notes.closeError"),
    Reopen("notes.noteReopened", "notes.reopenError"),
}

/** `NoteDetail.vue`: a note's thread with its status and, with the account connected, a composer pinned below. */
@Composable
fun NoteDetail(route: Route.Note) {
    val container = LocalAppContainer.current
    val raise = LocalSheetRaise.current
    val map = LocalMapCanvasState.current
    val context = LocalContext.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    val connected = rememberOsmConnected()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val id = route.id.toLongOrNull()
    var note by remember(id) { mutableStateOf(id?.let(container.notesStore::note)) }
    var loading by remember(id) { mutableStateOf(note == null) }
    var text by rememberSaveable(id) { mutableStateOf("") }
    var sending by remember { mutableStateOf<NoteAction?>(null) }

    fun show(found: OsmNote) {
        val point = Coordinates(found.lat, found.lng)
        map.selection = MapSelection(route, point, null)
        map.flyTo(point, NOTE_ZOOM)
    }

    LaunchedEffect(id) {
        id ?: return@LaunchedEffect run { loading = false }
        runCatching { container.notesService.fetch(id) }.getOrNull()?.let { note = it }
        loading = false
    }
    val located = note?.let { Coordinates(it.lat, it.lng) }
    LaunchedEffect(located, map.isStyleLoaded) {
        if (located != null && map.isStyleLoaded) note?.let(::show)
    }
    DisposableEffect(route) { onDispose { if (map.selection?.owner == route) map.selection = null } }

    fun send(action: NoteAction, run: suspend () -> OsmNote) {
        sending = action
        scope.launch {
            try {
                note = run()
                text = ""
                container.historyStore.show(translate(action.success))
            } catch (e: java.io.IOException) {
                container.historyStore.error(translate(action.failure))
            } finally {
                sending = null
            }
        }
    }

    val blocks by container.blocksStore.blocks.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("notes.noteTitle", mapOf("id" to route.id))) {
            note?.let { current ->
                StatusChip(current.isOpen)
                IconButton(onClick = { openInAppBrowser(context, "${container.osmAccount.osmWebUrl}/note/${current.id}") }) {
                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = t("notes.viewOnOsm"))
                }
                ContentActionsMenu(ReportTarget.note(current), t("moderation.reportNote"))
            }
        }
        val current = note
        Box(Modifier.weight(1f)) {
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                current == null -> Text(t("quickEdit.loadError"), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    item {
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            NoteHeadIcon(!current.isOpen)
                            Text(t("notes.noteTitle", mapOf("id" to current.id.toString())), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    itemsIndexed(current.comments.filterNot { container.blocksStore.isBlocked(it.uid?.let(AuthorKey::osm), blocks) }) { _, comment ->
                        NoteCommentRow(comment, container.osmAccount.displayName(records), container.osmAccount.avatarUrl(records))
                    }
                }
            }
        }
        if (current != null && (connected || container.osmAccount.isConnectOffered)) {
            val hidden = LocalSheetHiddenBottom.current
            Surface(color = MaterialTheme.colorScheme.baseContainer, modifier = Modifier.offset { IntOffset(0, -hidden().roundToInt()) }.imePadding().onFocusChanged { if (it.hasFocus) raise() }) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val trimmed = text.trim()
                    when {
                        !connected -> OsmConnectButton(prominent = false, modifier = Modifier.fillMaxWidth())
                        current.isOpen -> {
                            OutlinedTextField(
                                text, { text = it },
                                Modifier.fillMaxWidth(),
                                placeholder = { Text(t("notes.commentPlaceholder")) },
                                minLines = 2, maxLines = 6,
                                shape = RoundedCornerShape(16.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { send(NoteAction.Close) { container.notesService.close(current.id, trimmed.ifEmpty { null }) } },
                                    enabled = sending == null,
                                    modifier = Modifier.weight(1f),
                                ) { ActionLabel(sending == NoteAction.Close, "CheckCircle", t(if (trimmed.isEmpty()) "notes.resolve" else "notes.commentAndResolve")) }
                                Button(
                                    onClick = { send(NoteAction.Comment) { container.notesService.comment(current.id, trimmed) } },
                                    enabled = sending == null && trimmed.isNotEmpty(),
                                    modifier = Modifier.weight(1f),
                                ) { ActionLabel(sending == NoteAction.Comment, "Send", t("notes.comment")) }
                            }
                        }
                        else -> FilledTonalButton(
                            onClick = { send(NoteAction.Reopen) { container.notesService.reopen(current.id, trimmed.ifEmpty { null }) } },
                            enabled = sending == null,
                            modifier = Modifier.fillMaxWidth(),
                        ) { ActionLabel(sending == NoteAction.Reopen, "RotateCcw", t("notes.reopen")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionLabel(busy: Boolean, icon: String, label: String) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    } else {
        LucideIcon(icon, 18.dp)
        Text(label, Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** `notes.open` in green, or `notes.closed` in the muted colours. */
@Composable
private fun StatusChip(open: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        t(if (open) "notes.open" else "notes.closed"),
        style = MaterialTheme.typography.labelMedium,
        color = if (open) PositiveColor else colors.onSurfaceVariant,
        modifier = Modifier
            .background(if (open) PositiveColor.copy(alpha = 0.14f) else colors.surfaceContainerHighest, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** The disc that heads a note, with the resolved check. */
@Composable
fun NoteHeadIcon(closed: Boolean, size: Dp = 32.dp) {
    Box {
        NoteDisc(size)
        if (closed) NoteResolvedBadge(Modifier.align(Alignment.BottomEnd))
    }
}
