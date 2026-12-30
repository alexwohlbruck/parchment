package app.parchment.components.command

import android.app.Activity
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.lib.command.ArgumentKind
import app.parchment.lib.command.ArgumentOption
import app.parchment.lib.command.Command
import app.parchment.lib.command.CommandArgument
import app.parchment.lib.command.CommandCategory
import app.parchment.lib.command.CommandId
import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.i18n.APP_LANGUAGES
import app.parchment.lib.i18n.appLocaleTag
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.setAppLanguage
import app.parchment.lib.map.MapSwitch
import app.parchment.lib.map.follows
import app.parchment.lib.map.CompassVisibility
import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.ZoomVisibility
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.lib.streetview.ControlVisibility
import app.parchment.router.AppNavigator
import app.parchment.router.LibraryKind
import app.parchment.router.Route
import app.parchment.stores.ColorSchemePreference
import app.parchment.stores.MapSettings
import app.parchment.stores.UnitSystem
import app.parchment.styles.AccentChoice
import app.parchment.styles.LocalDarkTheme
import app.parchment.styles.id
import app.parchment.styles.swatch
import app.parchment.styles.wallpaperColorScheme

private class GotoPage(val key: String, val icon: Int, val route: Route, val library: Boolean = false)

private val GOTO_PAGES = listOf(
    GotoPage("map", R.drawable.ic_map, Route.Map),
    GotoPage("dashboard", R.drawable.ic_grid_view, Route.Dashboard),
    GotoPage("directions", R.drawable.ic_directions, Route.Directions()),
    GotoPage("collections", R.drawable.ic_bookmark, Route.Library(LibraryKind.Collections), library = true),
    GotoPage("routes", R.drawable.ic_route, Route.Library(LibraryKind.Routes), library = true),
    GotoPage("trips", R.drawable.ic_bookmark_added, Route.Library(LibraryKind.Trips), library = true),
    GotoPage("layers", R.drawable.ic_layers, Route.Library(LibraryKind.Layers), library = true),
    GotoPage("canvases", R.drawable.ic_brush, Route.Library(LibraryKind.Canvases), library = true),
    GotoPage("lookout", R.drawable.ic_radar, Route.Lookout),
    GotoPage("timeline", R.drawable.ic_history, Route.Timeline()),
    GotoPage("settings", R.drawable.ic_settings, Route.Settings),
)

private val MAP_LABELS = listOf("poiLabels", "roadLabels", "transitLabels", "placeLabels")
private val MAP_CONTROLS = listOf("zoom", "compass", "streetView")
private val POI_STYLES = listOf("badge" to "settings.mapSettings.style.poiStyleBadge", "glyph" to "settings.mapSettings.style.poiStyleGlyph")
private val GRID_SNAP_LABELS = mapOf(
    GridSnapMode.Off to "gridSnapModeOff", GridSnapMode.NorthUp to "gridSnapModeNorthUp", GridSnapMode.All to "gridSnapModeAll",
)

/**
 * The web's command registry (`command.store`) for what the app has: one UI theme, so UI style, corner radius, camera
 * control and indoor maps aren't offered, and Choose map engine only where there is a second engine. The palette runs Search itself; [onSignOut]
 * asks first, as every sign-out does.
 */
@Composable
fun rememberCommands(navigator: AppNavigator, onSignOut: () -> Unit): List<Command> {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val t = rememberTranslate()
    val askOffered = rememberAskOffered()
    val wide = LocalLayoutMode.current.wide
    val dark = LocalDarkTheme.current
    val wallpaper = wallpaperColorScheme(dark).primary.toArgb().toLong()
    val signedIn = container.authStore.me.collectAsStateWithLifecycle().value != null
    val styles = container.basemapStyleService.styleNames
    val engineStore = container.mapEngineStore
    val chooseEngine by engineStore.offered.collectAsStateWithLifecycle()
    val engine by engineStore.engine.collectAsStateWithLifecycle()
    return remember(t, askOffered, wide, dark, signedIn, styles, chooseEngine, engine) {
        val mapStore = container.mapStore
        val themeStore = container.themeStore
        val appStore = container.appStore
        val powerStore = container.powerStore
        fun settings() = mapStore.settings.value
        fun shown(on: Boolean) = t("palette.toggleState.${if (on) "shown" else "hidden"}")
        fun optional(key: String) = t(key).takeIf { it != key }
        fun command(
            id: String,
            icon: Int,
            category: CommandCategory = CommandCategory.General,
            argument: CommandArgument? = null,
            shortcut: ShortcutAction? = null,
            run: (String?) -> Unit,
        ) = Command(
            id = id, name = t("palette.commands.$id.name"), icon = icon, description = optional("palette.commands.$id.description"),
            keywords = optional("palette.commands.$id.keywords"), category = category, shortcut = shortcut, argument = argument, run = run,
        )
        fun argument(commandId: String, argumentId: String, kind: ArgumentKind = ArgumentKind.List, selected: () -> String? = { null }, options: () -> List<ArgumentOption>) =
            CommandArgument(t("palette.commands.$commandId.arguments.$argumentId.name"), kind, options, selected)
        fun toggle(id: String, icon: Int, change: (MapSettings) -> MapSettings) = command(id, icon, CommandCategory.Map) { mapStore.update(change) }

        listOfNotNull(
            command(
                CommandId.SEARCH, R.drawable.ic_search, shortcut = ShortcutAction.FocusSearch,
                argument = CommandArgument(t("palette.commands.search.arguments.places.name"), ArgumentKind.Search),
            ) {},
            command(CommandId.ASK, R.drawable.ic_contact_support) { navigator.navigate(Route.Ask()) }.takeIf { askOffered },
            command(
                CommandId.GOTO, R.drawable.ic_arrow_forward,
                argument = argument(CommandId.GOTO, "page") {
                    GOTO_PAGES.map { page ->
                        ArgumentOption(page.key, t("palette.commands.goto.pages.${page.key}"), if (page.library) t("library.title") else null, page.icon)
                    }
                },
            ) { key -> GOTO_PAGES.firstOrNull { it.key == key }?.let { navigator.navigate(it.route) } },
            command(CommandId.TOGGLE_THEME, R.drawable.ic_contrast, CommandCategory.Appearance) {
                themeStore.setColorScheme(if (dark) ColorSchemePreference.Light else ColorSchemePreference.Dark)
            },
            command(
                CommandId.UPDATE_THEME_COLOR, R.drawable.ic_palette, CommandCategory.Appearance,
                argument = argument(CommandId.UPDATE_THEME_COLOR, "color", ArgumentKind.Color, { themeStore.accent.value.id }) {
                    AccentChoice.entries.map { accent ->
                        when (accent) {
                            AccentChoice.Wallpaper -> ArgumentOption(accent.id, t("settings.appearance.appTheme.color.values.wallpaper"), swatch = wallpaper)
                            is AccentChoice.Accent -> ArgumentOption(accent.id, t("settings.appearance.appTheme.color.values.${accent.color.id}"), swatch = accent.color.swatch.toArgb().toLong())
                        }
                    }
                },
            ) { id -> themeStore.setAccent(AccentChoice.parse(id)) },
            command(
                CommandId.CHOOSE_MAP_ENGINE, R.drawable.ic_settings, CommandCategory.Map,
                argument = argument(CommandId.CHOOSE_MAP_ENGINE, "engine", selected = { engineStore.engine.value.id }) {
                    MapEngineId.entries.map {
                        val key = "palette.commands.chooseMapEngine.arguments.engine.values.${it.id}"
                        ArgumentOption(it.id, t("$key.name"), t("$key.description"))
                    }
                },
            ) { id -> engineStore.choose(MapEngineId.from(id)) }.takeIf { chooseEngine },
            command(
                CommandId.MAP_PROJECTION, R.drawable.ic_public, CommandCategory.Map,
                argument = argument(CommandId.MAP_PROJECTION, "projection", selected = { settings().mapProjection.id }) {
                    MapProjection.entries.map { ArgumentOption(it.id, t("palette.commands.mapProjection.arguments.projection.values.${it.id}")) }
                },
            ) { id -> mapStore.update { it.copy(projection = id ?: it.projection) } }.takeIf { engine.follows(MapSwitch.Projection) },
            command(
                CommandId.MAP_STYLE, R.drawable.ic_map, CommandCategory.Map,
                argument = argument(CommandId.MAP_STYLE, "style", selected = { settings().mapStyle }) { styles.map { (id, name) -> ArgumentOption(id, name) } },
            ) { id -> id?.let(mapStore::setMapStyle) },
            command(CommandId.OPEN_HOTKEYS_MENU, R.drawable.ic_info) { (context as? Activity)?.requestShowKeyboardShortcuts() },
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) command(
                CommandId.UPDATE_LANGUAGE, R.drawable.ic_translate,
                argument = argument(CommandId.UPDATE_LANGUAGE, "language", selected = { appLocaleTag(locale) }) {
                    APP_LANGUAGES.map { (tag, name) -> ArgumentOption(tag, name) }
                },
            ) { tag -> tag?.let { setAppLanguage(context, it) } } else null,
            toggle(CommandId.TOGGLE_3D_BUILDINGS, R.drawable.ic_domain) { it.withBuildings3d(!it.buildings3d) }.takeIf { engine.follows(MapSwitch.Buildings3d) },
            toggle(CommandId.TOGGLE_3D_TERRAIN, R.drawable.ic_landscape) { it.withTerrain3d(!it.terrain3d) },
            toggle(CommandId.TOGGLE_3D_OBJECTS, R.drawable.ic_park) { it.copy(objects3d = !it.objects3d) }.takeIf { engine.follows(MapSwitch.Objects3d) },
            command(
                CommandId.MAP_SHADOWS, R.drawable.ic_light_mode, CommandCategory.Map,
                argument = argument(CommandId.MAP_SHADOWS, "mode", selected = { settings().shadows }) {
                    ShadowMode.entries.map { ArgumentOption(it.id, t("settings.mapSettings.configuration.shadows.values.${it.id}")) }
                },
            ) { id -> ShadowMode.entries.firstOrNull { it.id == id }?.let(mapStore::setShadowMode) },
            toggle(CommandId.TOGGLE_HD_ROADS, R.drawable.ic_add_road) { it.copy(hdRoads = !it.hdRoadsOn) }.takeIf { engine.follows(MapSwitch.HdRoads) },
            command(
                CommandId.TOGGLE_MAP_LABELS, R.drawable.ic_signpost, CommandCategory.Map,
                argument = argument(CommandId.TOGGLE_MAP_LABELS, "label") {
                    MAP_LABELS.map { ArgumentOption(it, t("settings.mapSettings.configuration.$it"), shown(labelShown(settings(), it))) }
                },
            ) { label -> mapStore.update { toggleLabel(it, label) } }.takeIf { engine.follows(MapSwitch.Labels) },
            command(
                CommandId.TOGGLE_MAP_CONTROL, R.drawable.ic_tune, CommandCategory.Map,
                argument = argument(CommandId.TOGGLE_MAP_CONTROL, "control") {
                    MAP_CONTROLS.map { ArgumentOption(it, t("settings.mapSettings.controls.$it"), shown(controlShown(settings(), it, wide))) }
                },
            ) { control -> mapStore.update { toggleControl(it, control, wide) } },
            command(
                CommandId.PLACE_ICON_STYLE, R.drawable.ic_pin_drop, CommandCategory.Map,
                argument = argument(CommandId.PLACE_ICON_STYLE, "style", selected = { settings().poiStyle }) { POI_STYLES.map { (id, key) -> ArgumentOption(id, t(key)) } },
            ) { id -> id?.let(mapStore::setPoiStyle) }.takeIf { engine.follows(MapSwitch.PoiStyle) },
            toggle(CommandId.TOGGLE_NORTH_UP_SNAP, R.drawable.ic_explore) { it.copy(northUpSnap = !it.northUpSnap) },
            command(
                CommandId.GRID_SNAP, R.drawable.ic_grid_3x3, CommandCategory.Map,
                argument = argument(CommandId.GRID_SNAP, "mode", selected = { settings().gridSnapMode }) {
                    GridSnapMode.entries.map { ArgumentOption(it.id, t("settings.mapSettings.rotation.${GRID_SNAP_LABELS.getValue(it)}")) }
                },
            ) { id -> mapStore.update { it.copy(gridSnapMode = id ?: it.gridSnapMode) } },
            command(
                CommandId.UPDATE_UNIT_SYSTEM, R.drawable.ic_straighten,
                argument = argument(CommandId.UPDATE_UNIT_SYSTEM, "units", selected = { appStore.unitSystem.value.id }) {
                    UnitSystem.entries.map { ArgumentOption(it.id, t("settings.behavior.units.${it.id}")) }
                },
            ) { id -> UnitSystem.from(id)?.let(appStore::setUnitSystem) },
            command(
                CommandId.BATTERY_SAVER, R.drawable.ic_eco,
                argument = argument(CommandId.BATTERY_SAVER, "level", selected = { powerStore.choice.value.id }) {
                    PowerSaver.entries.map { ArgumentOption(it.id, t("settings.behavior.batterySaver.values.${it.id}")) }
                },
            ) { id -> PowerSaver.from(id)?.let(powerStore::setChoice) },
            command(CommandId.SIGN_OUT, R.drawable.ic_logout) { onSignOut() }.takeIf { signedIn },
        ).sortedBy { CommandId.ORDER.indexOf(it.id) }
    }
}

private fun labelShown(settings: MapSettings, label: String) = when (label) {
    "poiLabels" -> settings.poiLabels
    "roadLabels" -> settings.roadLabels
    "transitLabels" -> settings.transitLabels
    else -> settings.placeLabels
}

private fun toggleLabel(settings: MapSettings, label: String?): MapSettings = when (label) {
    "poiLabels" -> settings.copy(poiLabels = !settings.poiLabels)
    "roadLabels" -> settings.copy(roadLabels = !settings.roadLabels)
    "transitLabels" -> settings.copy(transitLabels = !settings.transitLabels)
    "placeLabels" -> settings.copy(placeLabels = !settings.placeLabels)
    else -> settings
}

private fun controlShown(settings: MapSettings, control: String, wide: Boolean) = when (control) {
    "zoom" -> settings.zoomVisibility(wide) == ZoomVisibility.Always
    "compass" -> settings.compassVisibility != CompassVisibility.Never
    else -> ControlVisibility.from(settings.streetView, wide) != ControlVisibility.Never
}

/** Shown flips to Never; hidden to Always, as the web's toggle does. */
private fun toggleControl(settings: MapSettings, control: String?, wide: Boolean): MapSettings {
    val next = if (control != null && controlShown(settings, control, wide)) "never" else "always"
    return when (control) {
        "zoom" -> settings.copy(zoom = next)
        "compass" -> settings.copy(compass = next)
        "streetView" -> settings.copy(streetView = next)
        else -> settings
    }
}
