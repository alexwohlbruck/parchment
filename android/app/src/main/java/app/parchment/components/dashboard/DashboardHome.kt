package app.parchment.components.dashboard

import app.parchment.components.ui.groupedContainer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import app.parchment.lib.dashboard.TileStatus
import app.parchment.components.command.Keycap
import app.parchment.components.command.rememberPaletteAvailable
import app.parchment.components.ui.HoverTooltip
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.lib.shortcuts.chordFor
import app.parchment.lib.shortcuts.keycaps
import app.parchment.components.ui.focusOutline
import app.parchment.components.ui.LARGE_TEXT_SCALE
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.ui.predictiveBackCollapse
import app.parchment.components.ui.rememberPredictiveBack
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.sync.SyncStatusChip

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import app.parchment.components.search.SearchSession
import app.parchment.components.search.SearchSuggestionList
import app.parchment.components.search.rememberSearchRoutes
import app.parchment.components.search.rememberSearchSuggestions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.SectionHeader
import app.parchment.lib.color.ThemeColor
import app.parchment.components.library.bookmarks.FrequentPlacesRow
import app.parchment.components.recents.RecentsSection
import app.parchment.lib.text.capitalize
import app.parchment.router.LibraryKind
import app.parchment.router.Route

val DASHBOARD_INSET = 12.dp
val SEARCH_HEIGHT = 48.dp

/** The search row's height: 48 dp, growing with the font scale so its text never clips. */
@Composable
fun rememberSearchHeight(): Dp {
    val lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
    return maxOf(SEARCH_HEIGHT, with(LocalDensity.current) { lineHeight.toDp() } + 24.dp)
}
private val SECTIONS_TOP = 12.dp

private data class DashboardTile(@StringRes val title: Int, @DrawableRes val icon: Int, val color: ThemeColor, val route: Route)

private val libraryTiles = listOf(
    DashboardTile(R.string.library__entities__collections__title__plural, R.drawable.ic_folder, ThemeColor.Cobalt, Route.Library(LibraryKind.Collections)),
    DashboardTile(R.string.library__entities__routes__title__plural, R.drawable.ic_route, ThemeColor.Forest, Route.Library(LibraryKind.Routes)),
    DashboardTile(R.string.library__entities__layers__title__plural, R.drawable.ic_layers, ThemeColor.Coral, Route.Library(LibraryKind.Layers)),
    DashboardTile(R.string.library__entities__canvases__title__plural, R.drawable.ic_map, ThemeColor.Iris, Route.Library(LibraryKind.Canvases)),
)

private fun navigationTiles(askOffered: Boolean, askRoute: Route.Ask) = listOfNotNull(
    DashboardTile(R.string.directions__title, R.drawable.ic_navigation, ThemeColor.Forest, Route.Directions()),
    DashboardTile(R.string.ask__title, R.drawable.ic_contact_support, ThemeColor.Teal, askRoute).takeIf { askOffered },
    DashboardTile(R.string.palette__commands__goto__pages__lookout, R.drawable.ic_radar, ThemeColor.Violet, Route.Lookout),
    DashboardTile(R.string.timeline__title, R.drawable.ic_history, ThemeColor.Amber, Route.Timeline()),
    DashboardTile(R.string.offlineMaps__title, R.drawable.ic_cloud_download, ThemeColor.Cobalt, Route.OfflineMaps),
    DashboardTile(R.string.settings__title, R.drawable.ic_settings, ThemeColor.Parchment, Route.Settings),
)

/** The home sheet's content: the search row, then the library, navigation and recents below it. */
@Composable
fun DashboardHome(
    scrollState: ScrollState,
    libraryAlpha: () -> Float,
    restAlpha: () -> Float,
    /** Where the library section ends, from the top of the sheet, which the half height rests just below. */
    onLibraryBottom: (Dp) -> Unit,
    search: SearchSession,
    onSearchFocus: () -> Unit,
    /** Opens what search picked or committed, ending search. */
    onSearchOpen: (Route) -> Unit,
    onNavigate: (Route) -> Unit,
    /** The sync and account controls beside search; null where the desktop sidebar's footer holds them. */
    account: (@Composable (size: Dp) -> Unit)?,
    modifier: Modifier = Modifier,
    /** The Navigation tiles; the desktop sidebar carries them instead, as the web's desktop does. */
    showNavigation: Boolean = true,
    /** The search row and its suggestions; the desktop list pane puts Material's docked search bar above instead. */
    showSearch: Boolean = true,
) {
    val routes = rememberSearchRoutes()
    val searchHeight = rememberSearchHeight()
    val askOffered = rememberAskOffered()
    val statuses = rememberTileStatuses()
    val scope = rememberCoroutineScope()
    val searchBack = rememberPredictiveBack(enabled = search.active) { search.end() }
    Column(modifier.fillMaxSize()) {
        if (showSearch) SearchRow(
            search,
            onFocus = onSearchFocus,
            onSubmit = { text -> if (text.isNotBlank()) onSearchOpen(routes.query(text)) },
            account = account,
            modifier = Modifier.padding(DASHBOARD_INSET),
        )
        if (showSearch && search.active) {
            SearchSuggestionList(rememberSearchSuggestions(search), onOpen = { scope.launch { onSearchOpen(routes.suggestion(it)) } }, Modifier.weight(1f).predictiveBackCollapse(searchBack))
            return@Column
        }
        val density = LocalDensity.current
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = DASHBOARD_INSET)
                .padding(top = SECTIONS_TOP, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(
                Modifier
                    .graphicsLayer { alpha = libraryAlpha() }
                    .onSizeChanged { onLibraryBottom(searchHeight + DASHBOARD_INSET * 2 + SECTIONS_TOP + with(density) { it.height.toDp() }) },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TileSection(stringResource(R.string.library__title), libraryTiles, statuses, onNavigate)
                FrequentPlacesRow(Modifier.bleed(DASHBOARD_INSET), contentPadding = PaddingValues(horizontal = DASHBOARD_INSET))
            }
            Column(Modifier.graphicsLayer { alpha = restAlpha() }, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (showNavigation) TileSection(stringResource(R.string.navigation__title), navigationTiles(askOffered, statuses.askRoute), statuses, onNavigate)
                RecentsSection(scrollState, onOpen = onSearchOpen)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun SearchRow(
    search: SearchSession,
    onFocus: () -> Unit,
    onSubmit: (String) -> Unit,
    account: (@Composable (size: Dp) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val height = rememberSearchHeight()
    // The row's own width, not the window's: a book posture's card or a narrow window both leave it short.
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val narrow = maxWidth < NARROW_SEARCH_ROW
    Row(
        modifier = Modifier.fillMaxWidth().height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 10.dp),
    ) {
        SearchField(search, onFocus, onSubmit, Modifier.weight(1f), keycap = !narrow)
        if (!search.active && account != null) {
            SyncStatusChip()
            account(height)
        }
    }
    }
}

/** Below this the search row drops the palette keycap and tightens its gaps, so the field keeps 160 dp (340 dp less the insets). */
private val NARROW_SEARCH_ROW = 316.dp

/**
 * The search bar's field at the sheet's compact 48dp height; the stock input field is fixed at 56dp. While searching, its
 * leading icon is a back arrow that leaves search and a trailing clear button empties it, as Material's search view has.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(search: SearchSession, onFocus: () -> Unit, onSubmit: (String) -> Unit, modifier: Modifier = Modifier, keycap: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val focusManager = LocalFocusManager.current
    LaunchedEffect(search) {
        launch { snapshotFlow { search.active }.collect { if (it) onFocus() } }
        snapshotFlow { search.query.text.isNotEmpty() }.collect { if (it) search.active = true }
    }
    Surface(
        shape = SearchBarDefaults.inputFieldShape,
        color = SearchBarDefaults.colors().containerColor,
        modifier = modifier.fillMaxHeight(),
    ) {
        BasicTextField(
            state = search.query,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.primary),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { onSubmit(search.query.text.toString()) },
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event -> searchFieldKey(event, search, focusManager) }
                .focusRequester(search.focus)
                .onFocusChanged {
                    search.hasFocus = it.isFocused
                    if (it.isFocused && !search.focusQuietly) search.active = true
                    search.focusQuietly = false
                },
            decorator = { field ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (search.active) {
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            search.end()
                        }) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back), tint = colors.onSurfaceVariant)
                        }
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 12.dp),
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        if (search.query.text.isEmpty()) {
                            Text(stringResource(R.string.palette__placeholder__default), style = textStyle, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                        field()
                    }
                    if (search.query.text.isNotEmpty()) {
                        IconButton(onClick = { search.query.clearText() }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__clearSearch), tint = colors.onSurfaceVariant)
                        }
                    } else if (!search.active && keycap && rememberPaletteAvailable()) {
                        PaletteKeycap()
                    } else {
                        Spacer(Modifier.width(16.dp))
                    }
                }
            },
        )
    }
}

@Composable
private fun TileSection(title: String, tiles: List<DashboardTile>, statuses: TileStatuses, onNavigate: (Route) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title)
        val columns = LocalScreenLayout.current.tileColumns(LocalDensity.current.fontScale, LARGE_TEXT_SCALE)
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { TileCard(it, statuses.of(it.route), { onNavigate(it.route) }, Modifier.weight(1f)) }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TileCard(tile: DashboardTile, status: TileStatus?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val title = capitalize(stringResource(tile.title))
    val statusText = status?.let { tileStatusText(it) }
    Card(
        onClick = onClick,
        modifier = modifier
            .focusOutline(MaterialTheme.shapes.large)
            .semantics(mergeDescendants = true) {
                contentDescription = title
                statusText?.let { stateDescription = it }
            },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer),
    ) {
      Box {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                ItemIcon(painterResource(tile.icon), color = tile.color, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
                if (status != null) TileStatusBadge(status, Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp))
            }
            // One word never breaks mid-word in a narrow card's columns: it shrinks to 3/4 size first, as on iOS.
            val style = MaterialTheme.typography.titleSmall
            val oneLine = LocalDensity.current.fontScale < LARGE_TEXT_SCALE
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = style,
                    maxLines = if (oneLine) 1 else Int.MAX_VALUE,
                    autoSize = if (oneLine) TextAutoSize.StepBased(minFontSize = style.fontSize * 0.75f, maxFontSize = style.fontSize) else null,
                )
                if (statusText != null) {
                    Text(
                        statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status?.error == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (oneLine) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (status?.indicator == TileStatus.Indicator.Progress) {
            TileProgressBar(status, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 3.dp))
        }
      }
    }
}

/** Widens a child past the column's side padding, so a sideways row scrolls to the sheet's edges. */
private fun Modifier.bleed(inset: Dp) = layout { measurable, constraints ->
    val extra = inset.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** Whether Ask's entry points show; loads access quietly once a session, while signed in (19). */
@Composable
fun rememberAskOffered(): Boolean {
    val container = LocalAppContainer.current
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val ask by container.askStore.state.collectAsStateWithLifecycle()
    val signedIn = me != null || container.askFixture
    if (container.tileStatusFixture != null) return true
    LaunchedEffect(signedIn) { if (signedIn) container.askService.loadAccess() }
    return signedIn && ask.isOffered
}

/** Esc clears the query, then leaves search, as the system search field does; ↓ moves to the first suggestion. */
private fun searchFieldKey(event: KeyEvent, search: SearchSession, focusManager: FocusManager): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.Escape -> {
            if (search.query.text.isNotEmpty()) {
                search.query.clearText()
            } else {
                focusManager.clearFocus()
                search.end()
            }
            true
        }
        Key.DirectionDown -> search.active && focusManager.moveFocus(FocusDirection.Down)
        else -> false
    }
}

/** The web's ⌘K hint in the search field on tablets and with a keyboard: Ctrl K, which opens the palette. */
@Composable
private fun PaletteKeycap() {
    val store = LocalAppContainer.current.commandStore
    val label = stringResource(R.string.palette__commands__openPalette__name)
    HoverTooltip(label, below = true) {
        Row(
            Modifier
                .padding(end = 8.dp)
                .clip(MaterialTheme.shapes.small)
                .focusOutline(MaterialTheme.shapes.small)
                .clickable(onClickLabel = label, onClick = store::openPalette)
                .semantics(mergeDescendants = true) { contentDescription = label }
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            keycaps(chordFor(ShortcutAction.CommandPalette) ?: return@Row).forEach { Keycap(it) }
        }
    }
}
