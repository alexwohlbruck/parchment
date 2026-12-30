package app.parchment.components.library.bookmarks

import app.parchment.components.ui.groupedContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.parchment.lib.library.bookmarkSeed
import app.parchment.router.Route
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.t
import app.parchment.lib.library.CUSTOM_FREQUENT_COLOR
import app.parchment.lib.library.CUSTOM_FREQUENT_ICON
import app.parchment.lib.library.FREQUENT_META
import app.parchment.lib.library.deriveExternalIds
import app.parchment.lib.library.frequentChipMeta
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.stores.place.colorFor
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates
import app.parchment.types.FrequentType
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** The shared frequents tile (13c *Frequents row*): 160 wide, at least 60 tall, 12 inside, a 32 dp icon 12 from its text. */
private val TILE_WIDTH = 160.dp
private val TILE_HEIGHT = 60.dp
private val TILE_PADDING = 12.dp

/** A frequent's title and subtitle (`FrequentPlacesRow`): the type or the custom name, then the address. */
@Composable
private fun frequentText(bookmark: Bookmark): Pair<String, String?> {
    val chip = frequentChipMeta(bookmark)
    val address = bookmark.address?.takeIf { it.isNotEmpty() }
    val labelKey = chip.labelKey
    return if (labelKey != null) t(labelKey) to (address ?: bookmark.name) else bookmark.name to address
}

/** `FrequentPlacesRow`: a tile per frequent, then the add tile, once the bookmarks have loaded. A tap starts directions; a long press opens the menu. */
@Composable
fun FrequentPlacesRow(modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp)) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val loaded by container.bookmarksStore.loaded.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val openSavedPlace = rememberOpenSavedPlace(navigator)
    var setting by remember { mutableStateOf<String?>(null) }
    val state = rememberLazyListState()
    if (!loaded) return
    val frequents = bookmarks.filter { !it.frequentType.isNullOrEmpty() }

    fun directions(bookmark: Bookmark) {
        val place = bookmarkSeed(bookmark) ?: return
        container.directionsStore.directionsTo(place, Coordinates(bookmark.lat, bookmark.lng))
        navigator.navigate(Route.Directions(container.directionsStore.query()))
    }

    LazyRow(
        modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
    ) {
        items(frequents, key = { it.id }) { bookmark ->
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.animateItem()) {
                FrequentTile(bookmark, onClick = { directions(bookmark) }, onLongClick = { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    Text(frequentText(bookmark).first, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    DropdownMenuItem(text = { Text(t("directions.directions")) }, onClick = { menu = false; directions(bookmark) })
                    DropdownMenuItem(text = { Text(t("general.open")) }, onClick = { menu = false; openSavedPlace(bookmark) })
                    DropdownMenuItem(
                        text = { Text(t("general.remove"), color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menu = false
                            scope.launch { container.savedPlaces.clearFrequent(bookmark.id) }
                        },
                    )
                }
            }
        }
        item(key = "add") { AddFrequentTile(compact = frequents.size >= 2) { setting = it } }
    }
    setting?.let { type -> SetFrequentDialog(type) { setting = null } }
}

/** A frequent's tile, filled like the dashboard's library tiles: its icon, then the type or custom name over the address. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FrequentTile(bookmark: Bookmark, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    val (title, subtitle) = frequentText(bookmark)
    val chip = frequentChipMeta(bookmark)
    val haptics = LocalHapticFeedback.current
    Card(
        modifier = modifier.width(TILE_WIDTH),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer),
    ) {
        Row(
            Modifier
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
                    onLongClickLabel = onLongClick?.let { t("general.more") },
                )
                .heightIn(min = TILE_HEIGHT)
                .padding(TILE_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DataItemIcon(chip.icon, chip.iconPack, chip.color, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** The dashed add tile at a tile's height: labelled while there are fewer than two frequents, then square. Its menu picks the type. */
@Composable
private fun AddFrequentTile(compact: Boolean, onPick: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val outline = MaterialTheme.colorScheme.outlineVariant
    val shape = MaterialTheme.shapes.large
    val label = t("dashboard.yourPlaces.add")
    Box {
        Row(
            Modifier
                .width(if (compact) TILE_HEIGHT else TILE_WIDTH)
                .height(TILE_HEIGHT)
                .clip(shape)
                .drawBehind {
                    val radius = shape.topStart.toPx(size, this)
                    drawRoundRect(outline, cornerRadius = CornerRadius(radius), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                }
                .clickable { menu = true }
                .semantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            if (!compact) Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            (FrequentType.ALL).forEach { type ->
                val meta = FREQUENT_META[type]
                DropdownMenuItem(
                    text = { Text(t("library.types.$type")) },
                    leadingIcon = { DataItemIcon(meta?.icon ?: CUSTOM_FREQUENT_ICON, "lucide", meta?.color ?: CUSTOM_FREQUENT_COLOR, size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost) },
                    onClick = {
                        menu = false
                        onPick(type)
                    },
                )
            }
        }
    }
}

/** `SetFrequentDialog` as a full-screen dialog: a name for Custom, then a place search around the map centre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetFrequentDialog(type: String, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val map = LocalMapCanvasState.current
    val scope = rememberCoroutineScope()
    val custom = type == FrequentType.CUSTOM
    val label = t("library.types.$type")
    val name = rememberTextFieldState()
    val query = rememberTextFieldState()
    var results by remember { mutableStateOf<List<AutocompleteResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val meta = FREQUENT_META[type]
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { if (!custom) focus.requestFocus() }
    LaunchedEffect(Unit) {
        snapshotFlow { query.text.toString().trim() }.collectLatest { text ->
            if (text.isEmpty()) {
                results = emptyList()
                loading = false
                return@collectLatest
            }
            delay(SEARCH_DEBOUNCE_MS)
            loading = results.isEmpty()
            results = runCatching { container.searchService.autocomplete(text, map.center() ?: Coordinates(0.0, 0.0)).results }
                .getOrDefault(emptyList()).filter { it.type != "category" }
            loading = false
        }
    }

    fun select(result: AutocompleteResult) {
        if (saving) return
        val place = resultPlace(result) ?: return
        val fields = container.savedPlaces.placeFields(place) ?: return
        saving = true
        scope.launch {
            val saved = container.savedPlaces.setFrequent(fields, type, name.text.toString().takeIf { custom })
            saving = false
            if (saved != null) onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(if (custom) t("dashboard.yourPlaces.setCustomTitle") else t("dashboard.yourPlaces.setTitle", mapOf("label" to label))) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close")) } },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DataItemIcon(meta?.icon ?: CUSTOM_FREQUENT_ICON, "lucide", meta?.color ?: CUSTOM_FREQUENT_COLOR, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
                    Text(
                        if (custom) t("dashboard.yourPlaces.setCustomDescription") else t("dashboard.yourPlaces.setDescription", mapOf("label" to label)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (custom) {
                    OutlinedTextField(
                        state = name,
                        label = { Text(t("dashboard.yourPlaces.customName")) },
                        placeholder = { Text(t("dashboard.yourPlaces.customNamePlaceholder")) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                OutlinedTextField(
                    state = query,
                    placeholder = { Text(t("dashboard.yourPlaces.searchPlaceholder")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                )
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    query.text.isBlank() -> Hint(t("dashboard.yourPlaces.searchHint"))
                    results.isEmpty() -> Hint(t("dashboard.yourPlaces.noResults"))
                    else -> LazyColumn {
                        items(results, key = { it.id }) { result ->
                            CompactListRow(
                                onClick = { select(result) },
                                leading = { DataItemIcon(result.icon ?: "MapPin", result.iconPack, result.color ?: palette.colorFor(result.iconCategory, dark = false), size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
                                headline = { Text(result.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supporting = result.description?.let { { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
}

/** An autocomplete result as a place (`resultToPlace`): its ids from the result id, the address after ` · `. */
private fun resultPlace(result: AutocompleteResult): Place? {
    val lat = result.lat ?: return null
    val lng = result.lng ?: return null
    val address = result.description?.let { if (" · " in it) it.substringAfter(" · ") else it }
    fun <T> local(value: T) = AttributedValue(value, "local")
    return Place(
        id = result.id,
        externalIds = deriveExternalIds(result.id),
        name = local<String?>(result.title),
        geometry = local(PlaceGeometry(type = "point", center = Coordinates(lat, lng))),
        address = address?.let { local(Address(formatted = it)) },
        placeType = local("place"),
    )
}

/** `BookmarkForm` in a dialog: the name and a clearable Frequent picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkEditDialog(bookmark: Bookmark, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState(bookmark.name)
    var frequent by remember { mutableStateOf(bookmark.frequentType) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("library.dialog.editBookmark.title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    state = name,
                    label = { Text(t("general.name")) },
                    placeholder = { Text(t("library.form.placeholders.bookmarkName")) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = frequent?.let { t("library.types.$it") } ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(t("library.form.frequent")) },
                        placeholder = { Text(t("library.form.placeholders.bookmarkType")) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    )
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.exposedDropdownSize()) {
                        DropdownMenuItem(text = { Text(t("library.form.placeholders.bookmarkType")) }, onClick = { frequent = null; expanded = false })
                        FrequentType.ALL.forEach { type ->
                            DropdownMenuItem(text = { Text(t("library.types.$type")) }, onClick = { frequent = type; expanded = false })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.text.isNotBlank(),
                onClick = {
                    val changes = mapOf("name" to JsonPrimitive(name.text.toString().trim()), "frequentType" to (frequent?.let(::JsonPrimitive) ?: JsonNull))
                    scope.launch { container.savedPlaces.updateBookmark(bookmark.id, changes) }
                    onDismiss()
                },
            ) { Text(t("general.save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}

private const val SEARCH_DEBOUNCE_MS = 150L
