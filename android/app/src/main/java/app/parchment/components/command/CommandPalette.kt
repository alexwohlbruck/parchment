package app.parchment.components.command

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.SignOutDialog
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.components.search.SearchSession
import app.parchment.components.search.SearchSuggestionList
import app.parchment.components.search.rememberSearchRoutes
import app.parchment.components.search.rememberSearchSuggestions
import app.parchment.components.ui.predictiveBackCollapse
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.lib.command.ArgumentKind
import app.parchment.lib.command.ArgumentOption
import app.parchment.lib.command.Command
import app.parchment.lib.command.CommandId
import app.parchment.lib.command.PaletteHeading
import app.parchment.lib.command.filterOptions
import app.parchment.lib.command.paletteSections
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.stringId
import app.parchment.lib.i18n.t
import app.parchment.lib.router.RoutePath
import app.parchment.lib.settings.SettingsIndex
import app.parchment.lib.settings.SettingsSearchEntry
import app.parchment.lib.shortcuts.chordFor
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import kotlinx.coroutines.launch

private const val SETTINGS_RESULT_LIMIT = 8
private val PANEL_WIDTH = 640.dp
private const val SCRIM_ALPHA = 0.32f
private val ROW_INSET = 8.dp

/** One selectable row: a command, a setting from the index, or an argument's option. */
private sealed interface PaletteItem {
    data class Run(val command: Command) : PaletteItem
    data class Setting(val entry: SettingsSearchEntry) : PaletteItem
    data class Option(val option: ArgumentOption) : PaletteItem
}

/** The list as drawn: headings between the items, which keep their own index for the highlight. */
private sealed interface PaletteLine {
    data class Heading(val text: String) : PaletteLine
    data class Item(val index: Int, val item: PaletteItem) : PaletteLine
}

/** Ctrl+K's palette over everything, when the palette is available (24f); also asks before a sign-out it ran. */
@Composable
fun CommandPaletteHost(navigator: AppNavigator) {
    val store = LocalAppContainer.current.commandStore
    val open by store.paletteOpen.collectAsStateWithLifecycle()
    val available = rememberPaletteAvailable()
    var signingOut by remember { mutableStateOf(false) }
    val commands = rememberCommands(navigator) { signingOut = true }
    LaunchedEffect(available) { if (!available) store.closePalette() }
    if (open && available) CommandPalette(commands, navigator, onDismiss = store::closePalette)
    if (signingOut) SignOutDialog { signingOut = false }
}

/**
 * The web's `CommandPalette` in M3: a field over a list in a centred `surfaceContainerHigh` panel under the top inset.
 * Commands come first (contextual, Frequent, then by category), settings once something's typed; a command with an
 * argument opens it in place, and Search shows the dashboard's suggestions. ↑ and ↓ move, Enter runs, Tab completes,
 * Esc goes back a level and then closes.
 */
@Composable
private fun CommandPalette(commands: List<Command>, navigator: AppNavigator, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.commandStore
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val session = remember { SearchSession().apply { active = true } }
    val query = session.query
    val text = query.text.toString()
    var step by remember { mutableStateOf<Command?>(null) }
    var highlight by remember { mutableIntStateOf(0) }
    val contextual by store.contextual.collectAsStateWithLifecycle()
    val uses by store.uses.collectAsStateWithLifecycle()
    val askOffered = rememberAskOffered()
    val routes = rememberSearchRoutes()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val settings = rememberSettingsEntries()

    val argument = step?.argument
    val searching = argument?.kind == ArgumentKind.Search
    val lines = remember(step, text, commands, contextual, uses, settings) {
        when {
            searching -> emptyList()
            argument != null -> {
                val options = filterOptions(argument.options(), text)
                listOf(PaletteLine.Heading(argument.name)) + options.mapIndexed { i, option -> PaletteLine.Item(i, PaletteItem.Option(option)) }
            }
            else -> commandLines(
                paletteSections(commands, contextual.values.flatten(), text, uses, System.currentTimeMillis()),
                SettingsIndex.search(settings, text, SETTINGS_RESULT_LIMIT),
                headingText = { heading ->
                    when (heading) {
                        is PaletteHeading.Context -> heading.name
                        PaletteHeading.Suggested -> t("palette.suggested")
                        is PaletteHeading.Category -> t(heading.category.headingKey)
                    }
                },
                settingsTitle = t("settings.title"),
            )
        }
    }
    val items = lines.filterIsInstance<PaletteLine.Item>()
    LaunchedEffect(step, text) {
        val selected = argument?.selected?.invoke()
        highlight = items.indexOfFirst { (it.item as? PaletteItem.Option)?.option?.value == selected }.takeIf { it >= 0 && text.isEmpty() } ?: 0
    }

    fun record(command: Command) {
        if (command.context == null && command.id != CommandId.SEARCH) store.record(command.id)
    }
    fun enter(command: Command) {
        step = command
        query.clearText()
    }
    fun run(item: PaletteItem) {
        when (item) {
            is PaletteItem.Run -> if (item.command.argument != null) enter(item.command) else {
                onDismiss()
                record(item.command)
                item.command.run(null)
            }
            is PaletteItem.Setting -> {
                onDismiss()
                navigator.navigate(RoutePath.parse("/settings/${item.entry.pageId}#${item.entry.sectionId}"))
            }
            is PaletteItem.Option -> step?.let { command ->
                onDismiss()
                record(command)
                command.run(item.option.value)
            }
        }
    }
    fun back() {
        if (step != null) {
            step = null
            query.clearText()
        } else {
            onDismiss()
        }
    }
    fun search(open: suspend () -> Route) = scope.launch {
        val route = open()
        onDismiss()
        navigator.navigate(route)
    }

    fun key(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val ctrl = event.isCtrlPressed || event.isMetaPressed
        return when (event.key) {
            Key.Escape -> true.also { back() }
            Key.K -> ctrl.also { if (it) onDismiss() }
            Key.DirectionDown -> if (searching) focusManager.moveFocus(FocusDirection.Down) else true.also { highlight = (highlight + 1).coerceAtMost(items.lastIndex.coerceAtLeast(0)) }
            Key.DirectionUp -> !searching && true.also { highlight = (highlight - 1).coerceAtLeast(0) }
            Key.Enter, Key.NumPadEnter -> when {
                searching -> text.isNotBlank() && true.also { search { routes.query(text.trim()) } }
                else -> items.getOrNull(highlight)?.let { run(it.item); true } ?: false
            }
            Key.Tab -> when {
                searching -> askOffered && text.isNotBlank() && true.also { search { Route.Ask(question = text.trim()) } }
                else -> ((items.getOrNull(highlight)?.item as? PaletteItem.Run)?.command?.takeIf { it.argument != null })?.let { enter(it); true } ?: false
            }
            Key.Backspace -> step != null && text.isEmpty() && true.also { back() }
            else -> false
        }
    }

    val predictiveBack = rememberPredictiveBack(enabled = true) { back() }
    val title = t("palette.commands.openPalette.name")
    DisposableEffect(container.keyShortcuts) { onDispose(container.keyShortcuts.hold()) }
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss).clearAndSetSemantics {},
        )
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val appear = remember { MutableTransitionState(false).apply { targetState = true } }
            AnimatedVisibility(
                appear,
                Modifier.align(Alignment.TopCenter),
                enter = fadeIn() + slideInVertically { -it / 12 },
            ) {
                val windowHeight = maxHeight
                Surface(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = (windowHeight * 0.1f).coerceIn(16.dp, 96.dp))
                        .widthIn(max = PANEL_WIDTH)
                        .fillMaxWidth()
                        .heightIn(max = windowHeight * 0.75f)
                        .predictiveBackCollapse(predictiveBack)
                        .semantics { paneTitle = title },
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                ) {
                    Column {
                        PaletteField(session, step, Modifier.focusRequester(focus).onPreviewKeyEvent(::key), onClose = onDismiss)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        when {
                            searching -> SearchSuggestionList(
                                rememberSearchSuggestions(session),
                                onOpen = { suggestion -> search { routes.suggestion(suggestion) } },
                                Modifier.height(windowHeight * 0.6f),
                            )
                            items.isEmpty() -> Text(
                                t(if (argument != null) "palette.commands.search.noResults" else "palette.noResults"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                            )
                            else -> PaletteList(lines, highlight, argument?.selected?.invoke(), argument?.kind, onHighlight = { highlight = it }, onRun = ::run)
                        }
                    }
                }
            }
            Box(
                Modifier.size(1.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = if (searching) "" else if (items.isEmpty()) t("palette.noResults") else t.plural("search.results.count", items.size, mapOf("n" to "${items.size}"))
                },
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
    }
}

/** The settings index's entries the user may open, translated, as Settings' own search builds them. */
@Composable
private fun rememberSettingsEntries(): List<SettingsSearchEntry> {
    val container = LocalAppContainer.current
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(granted, resources, configuration) {
        SettingsIndex.searchEntries(container.settingsIndex, granted, { key -> resources.stringId(key)?.let { resources.t(it) } })
    }
}

private fun commandLines(
    sections: List<app.parchment.lib.command.PaletteSection>,
    settings: List<SettingsSearchEntry>,
    headingText: (PaletteHeading) -> String,
    settingsTitle: String,
): List<PaletteLine> {
    var index = 0
    return buildList {
        sections.forEach { section ->
            add(PaletteLine.Heading(headingText(section.heading)))
            section.commands.forEach { add(PaletteLine.Item(index++, PaletteItem.Run(it))) }
        }
        if (settings.isNotEmpty()) {
            add(PaletteLine.Heading(settingsTitle))
            settings.forEach { add(PaletteLine.Item(index++, PaletteItem.Setting(it))) }
        }
    }
}

@Composable
private fun PaletteField(session: SearchSession, step: Command?, modifier: Modifier, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val placeholder = when (step?.argument?.kind) {
        null -> "palette.placeholder.command"
        ArgumentKind.Search -> "palette.placeholder.default"
        else -> "palette.placeholder.argument"
    }
    BasicTextField(
        state = session.query,
        textStyle = textStyle,
        cursorBrush = SolidColor(colors.primary),
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = modifier.fillMaxWidth().height(56.dp),
        decorator = { field ->
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(step?.icon ?: R.drawable.ic_search), contentDescription = null, tint = colors.onSurfaceVariant)
                step?.let { StepChip(it.name) }
                Box(Modifier.weight(1f)) {
                    if (session.query.text.isEmpty()) Text(t(placeholder), style = textStyle, color = colors.onSurfaceVariant, maxLines = 1)
                    field()
                }
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close"), tint = colors.onSurfaceVariant)
                }
            }
        },
    )
}

/** The command an argument belongs to, as the web's prefix chip in the field. */
@Composable
private fun StepChip(name: String) {
    Text(
        name,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun PaletteList(
    lines: List<PaletteLine>,
    highlight: Int,
    selected: String?,
    kind: ArgumentKind?,
    onHighlight: (Int) -> Unit,
    onRun: (PaletteItem) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(lines) { list.scrollToItem(0) }
    LaunchedEffect(highlight) {
        val at = lines.indexOfFirst { it is PaletteLine.Item && it.index == highlight }
        if (at < 0) return@LaunchedEffect
        val visible = list.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        // The heading above the first item comes into view with it.
        if (at <= first) list.animateScrollToItem(if (highlight == 0) 0 else at)
        else if (at >= last) list.animateScrollToItem((at - visible.size + 2).coerceAtLeast(0))
    }
    LazyColumn(state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 8.dp)) {
        lines.forEach { line ->
            when (line) {
                is PaletteLine.Heading -> item(key = "h:${line.text}") { Heading(line.text) }
                is PaletteLine.Item -> item(key = itemKey(line)) {
                    ItemRow(line.item, line.index == highlight, selected, kind, onHover = { onHighlight(line.index) }) { onRun(line.item) }
                }
            }
        }
    }
}

private fun itemKey(line: PaletteLine.Item) = when (val item = line.item) {
    is PaletteItem.Run -> "c:${item.command.context}:${item.command.id}"
    is PaletteItem.Setting -> "s:${item.entry.pageId}:${item.entry.sectionId}:${item.entry.title}"
    is PaletteItem.Option -> "o:${item.option.value}"
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun ItemRow(item: PaletteItem, highlighted: Boolean, selectedValue: String?, kind: ArgumentKind?, onHover: () -> Unit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) onHover() }
    val (title, description) = when (item) {
        is PaletteItem.Run -> (item.command.name + if (item.command.argument != null) "…" else "") to item.command.description
        is PaletteItem.Setting -> item.entry.title to item.entry.subtitle
        is PaletteItem.Option -> item.option.name to item.option.description
    }
    val isSelected = item is PaletteItem.Option && item.option.value == selectedValue
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET)
            .clip(MaterialTheme.shapes.large)
            .background(if (highlighted) colors.surfaceContainerHighest else Color.Transparent)
            .hoverable(hover)
            .clickable(interactionSource = hover, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .semantics { role = Role.Button; selected = highlighted || isSelected }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when {
            item is PaletteItem.Option && kind == ArgumentKind.Color -> Box(Modifier.size(20.dp).background(Color(item.option.swatch ?: 0), CircleShape))
            item is PaletteItem.Run -> Icon(painterResource(item.command.icon), contentDescription = null, tint = colors.onSurfaceVariant)
            item is PaletteItem.Setting -> Icon(painterResource(R.drawable.ic_settings), contentDescription = null, tint = colors.onSurfaceVariant)
            item is PaletteItem.Option -> item.option.icon?.let { Icon(painterResource(it), contentDescription = null, tint = colors.onSurfaceVariant) }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        (item as? PaletteItem.Run)?.command?.shortcut?.let(::chordFor)?.let { ChordHint(it) }
        if (isSelected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
    }
}
