package app.parchment.components.library.bookmarks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.collections.CollectionForm
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.FREQUENT_META
import app.parchment.lib.library.FREQUENT_TYPES
import app.parchment.lib.library.canWriteCollection
import app.parchment.lib.library.collectionIcon
import app.parchment.lib.library.collectionPickerOrder
import app.parchment.types.Collection
import kotlinx.coroutines.launch

/**
 * `CollectionPicker` as a modal bottom sheet: frequent quick-set (unless [showFrequents] is false), a search, the
 * collections the place can be filed in, Create new collection and Done. [fields] is what a new save records.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionPicker(fields: CreateBookmarkParams, showFrequents: Boolean, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val saved = container.savedPlaces
    val store = container.collectionsStore
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val collections by store.collections.collectAsStateWithLifecycle()
    val lastSaved by store.lastSavedId.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    val pending = remember { mutableStateMapOf<String, Boolean>() }
    var busy by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val order = remember { collectionPickerOrder(collections, lastSaved) }

    LaunchedEffect(Unit) { saved.loadPrivatePoints() }

    val bookmark = bookmarks.firstOrNull { app.parchment.lib.library.isSamePlace(fields.externalIds, it.externalIds) }
    val privatePoints = remember(points, fields.externalIds) { saved.privatePointsFor(fields.externalIds) }
    val memberOf = bookmark?.collectionIds.orEmpty().toSet() + privatePoints.keys
    fun isIn(collection: Collection) = pending[collection.id] ?: (collection.id in memberOf)

    val term = query.text.toString().trim().lowercase()
    val listed = collections
        .filter { canWriteCollection(it) && !it.locked && (it.archivedAt == null || it.id in memberOf) }
        .sortedBy { order[it.id] ?: Int.MAX_VALUE }
        .filter { term.isEmpty() || store.displayName(it).lowercase().contains(term) }

    fun toggle(collection: Collection) {
        if (busy) return
        busy = true
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        val adding = !isIn(collection)
        pending[collection.id] = adding
        scope.launch {
            try {
                when {
                    collection.isPrivate -> {
                        val point = privatePoints[collection.id]
                        if (point != null) saved.removeFromPrivateCollection(collection, point) else saved.saveToPrivateCollection(collection, fields)
                    }
                    bookmark != null -> saved.toggleMembership(bookmark, collection.id)
                    else -> saved.createBookmark(fields, listOf(collection.id))
                }
            } finally {
                pending.remove(collection.id)
                busy = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(Modifier.navigationBarsPadding()) {
            Text(t("library.actions.addToCollection"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (showFrequents) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FREQUENT_TYPES.forEach { type ->
                        val active = bookmark?.frequentType == type
                        val meta = FREQUENT_META.getValue(type)
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    if (active) bookmark?.let { saved.clearFrequent(it.id) } else saved.setFrequent(fields, type)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            colors = if (active) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors(),
                        ) {
                            DataItemIcon(meta.icon, "lucide", meta.color, size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost)
                            Text(t(meta.labelKey), maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
            OutlinedTextField(
                state = query,
                placeholder = { Text(t("library.actions.searchCollections")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                if (listed.isEmpty()) item {
                    Text(
                        if (term.isEmpty()) t("library.empty.noCollections") else t("library.empty.searchResults", mapOf("entityPlural" to t("library.entities.collections.title.plural"))),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                items(listed, key = { it.id }) { collection ->
                    CompactListRow(
                        modifier = Modifier.animateItem(),
                        onClick = { toggle(collection) },
                        leading = { CollectionItemIcon(collectionIcon(collection), size = ItemIconSize.Sm, lastSaved = collection.id == lastSaved) },
                        headline = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(store.displayName(collection), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (collection.isPrivate) LucideIcon("Lock", 12.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        trailing = {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                if (isIn(collection)) Icon(painterResource(R.drawable.ic_check), contentDescription = t("general.saved"), tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                }
                item {
                    CompactListRow(
                        onClick = { creating = true },
                        leading = {
                            Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        },
                        headline = { Text(t("library.actions.createNewCollection")) },
                    )
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(t("general.done")) }
        }
    }
    if (creating) {
        CollectionForm(
            editing = null,
            onDismiss = { creating = false },
            onSaved = { created -> toggle(created) },
        )
    }
}
