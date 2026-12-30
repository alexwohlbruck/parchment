package app.parchment.views.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.map.MapSwitch
import app.parchment.lib.map.follows
import app.parchment.lib.map.CompassVisibility
import app.parchment.lib.map.ZoomVisibility
import app.parchment.lib.map.PointerGestures
import app.parchment.components.ui.rememberHasPointerDevice
import app.parchment.components.command.rememberPaletteAvailable
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.lib.map.ShadowMode
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsChevron
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.canPickPhotorealistic
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SyncScopeToggle
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.router.Route
import app.parchment.stores.ColorSchemePreference
import app.parchment.styles.AccentChoice
import app.parchment.styles.LocalDarkTheme
import app.parchment.styles.id
import app.parchment.styles.swatch
import app.parchment.styles.wallpaperColorScheme

private val POI_STYLES = listOf(
    "badge" to R.string.settings__mapSettings__style__poiStyleBadge,
    "glyph" to R.string.settings__mapSettings__style__poiStyleGlyph,
)

/** Sections in page order, for landing on one from search. */
private val SECTIONS = listOf("app-theme", "theme", "configuration", "controls", "style")

@Composable
fun AppearancePage(route: Route.Appearance, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val themeStore = container.themeStore
    val mapStore = container.mapStore
    val selected by themeStore.colorScheme.collectAsStateWithLifecycle()
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    val engine by container.mapEngineStore.engine.collectAsStateWithLifecycle()

    val accent by themeStore.accent.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val topImagery = remember(settings.satelliteImagery, library, permissions) {
        val available = availableImagery(library.layers, canPickPhotorealistic(permissions))
        settings.satelliteImagery.firstNotNullOfOrNull { id -> available.firstOrNull { it.id == id } }?.name
    }

    val target = route.section
    SettingsPage(stringResource(R.string.settings__appearance__title), onBack, scrollToItem = SECTIONS.indexOf(target).takeIf { it >= 0 }) {
        item {
            SettingsSection(
                flash = target == "app-theme",
                title = stringResource(R.string.settings__appearance__appTheme__title),
                rows = listOf(
                    menuRow(
                        R.string.settings__appearance__appTheme__color__title, R.drawable.ic_palette,
                        options = AccentChoice.entries.map { it.id to it.label() },
                        selected = accent.id,
                        syncPath = "app.theme.accentColor".takeIf { accent != AccentChoice.Wallpaper },
                        onSelect = { themeStore.setAccent(AccentChoice.parse(it)) },
                        optionIcon = { id -> AccentDot(AccentChoice.parse(id)) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings__appearance__appTheme__theme__title),
                titleAccessory = { SyncScopeToggle("app.theme.colorScheme") },
                rows = ColorSchemePreference.entries.map { scheme ->
                    SettingsRow(
                        headline = scheme.label(),
                        leading = { SettingsIcon(painterResource(scheme.icon)) },
                        trailing = { RadioButton(selected = scheme == selected, onClick = null) },
                        onClick = { themeStore.setColorScheme(scheme) },
                    )
                },
            )
        }
        item {
            val experimental = stringResource(R.string.settings__mapSettings__configuration__experimental)
            SettingsSection(
                flash = target == "configuration",
                title = stringResource(R.string.settings__mapSettings__configuration__title),
                rows = listOfNotNull(
                    switchRow(R.string.settings__mapSettings__configuration__3dBuildings, R.drawable.ic_domain, settings.buildings3d, onChange = mapStore::setBuildings3d).takeIf { engine.follows(MapSwitch.Buildings3d) },
                    switchRow(R.string.settings__mapSettings__configuration__3dObjects, R.drawable.ic_park, settings.objects3d) { on ->
                        mapStore.update { it.copy(objects3d = on) }
                    }.takeIf { engine.follows(MapSwitch.Objects3d) },
                    switchRow(R.string.settings__mapSettings__configuration__season__toggle, R.drawable.ic_eco, settings.seasons) { on ->
                        mapStore.update { it.copy(seasons = on) }
                    }.takeIf { engine.follows(MapSwitch.Seasons) },
                    menuRow(
                        R.string.settings__mapSettings__configuration__shadows__title, R.drawable.ic_light_mode,
                        options = ShadowMode.entries.map { it.id to stringResource(it.label) },
                        selected = settings.shadowMode.id,
                        onSelect = { mapStore.setShadowMode(ShadowMode.from(it)) },
                    ),
                    switchRow(R.string.settings__mapSettings__configuration__3dTerrain, R.drawable.ic_landscape, settings.terrain3d, supporting = experimental, onChange = mapStore::setTerrain3d),
                    switchRow(R.string.settings__mapSettings__configuration__hdRoads, R.drawable.ic_add_road, settings.hdRoadsOn, supporting = experimental) { on ->
                        mapStore.update { it.copy(hdRoads = on) }
                    }.takeIf { engine.follows(MapSwitch.HdRoads) },
                    switchRow(
                        R.string.settings__mapSettings__configuration__indoorMaps, R.drawable.ic_door_open, settings.indoorMaps, syncPath = "app.map.indoorMaps",
                        supporting = stringResource(R.string.settings__mapSettings__configuration__indoorMapsDescription),
                    ) { on -> mapStore.update { it.copy(indoorMaps = on) } }.takeIf { engine.follows(MapSwitch.IndoorMaps) },
                    switchRow(R.string.settings__mapSettings__configuration__poiLabels, R.drawable.ic_info, settings.poiLabels, syncPath = "app.map.poiLabels") { on ->
                        mapStore.update { it.copy(poiLabels = on) }
                    }.takeIf { engine.follows(MapSwitch.Labels) },
                    switchRow(R.string.settings__mapSettings__configuration__roadLabels, R.drawable.ic_signpost, settings.roadLabels, syncPath = "app.map.roadLabels") { on ->
                        mapStore.update { it.copy(roadLabels = on) }
                    }.takeIf { engine.follows(MapSwitch.Labels) },
                    switchRow(R.string.settings__mapSettings__configuration__transitLabels, R.drawable.ic_train, settings.transitLabels, syncPath = "app.map.transitLabels") { on ->
                        mapStore.update { it.copy(transitLabels = on) }
                    }.takeIf { engine.follows(MapSwitch.Labels) },
                    switchRow(R.string.settings__mapSettings__configuration__placeLabels, R.drawable.ic_location_on, settings.placeLabels, syncPath = "app.map.placeLabels") { on ->
                        mapStore.update { it.copy(placeLabels = on) }
                    }.takeIf { engine.follows(MapSwitch.Labels) },
                ),
            )
        }
        item {
            val pointerSettings = rememberHasPointerDevice() || rememberPaletteAvailable()
            Column {
                SettingsSection(
                    flash = target == "controls",
                    title = stringResource(R.string.settings__mapSettings__controls__title),
                    rows = listOf(
                        menuRow(
                            R.string.settings__mapSettings__controls__zoom, R.drawable.ic_add,
                            options = ZoomVisibility.entries.map { it.id to stringResource(it.label) },
                            selected = settings.zoomVisibility(LocalLayoutMode.current.wide).id,
                            onSelect = { id -> mapStore.update { it.copy(zoom = id) } },
                            syncPath = "app.map.zoom",
                        ),
                        menuRow(
                            R.string.settings__mapSettings__controls__weather, R.drawable.ic_partly_cloudy_day,
                            options = listOf(
                                "always" to stringResource(R.string.settings__mapSettings__controls__visibility__always),
                                "never" to stringResource(R.string.settings__mapSettings__controls__visibility__never),
                            ),
                            selected = settings.weather,
                            onSelect = { id -> mapStore.update { it.copy(weather = id) } },
                        ),
                        menuRow(
                            R.string.settings__mapSettings__controls__compass, R.drawable.ic_explore,
                            options = CompassVisibility.entries.map { it.id to stringResource(it.label) },
                            selected = settings.compassVisibility.id,
                            onSelect = { id -> mapStore.update { it.copy(compass = id) } },
                            syncPath = "app.map.compass",
                        ),
                    ),
                )
                if (pointerSettings && engine.follows(MapSwitch.PointerGestures)) {
                    PointerGesturesItem(settings.pointerGesture) { choice -> mapStore.update { it.copy(pointerGestures = choice.id) } }
                }
            }
        }
        item {
            SettingsSection(
                flash = target == "style",
                title = stringResource(R.string.settings__mapSettings__style__title),
                rows = listOfNotNull(
                    menuRow(
                        R.string.settings__mapSettings__style__mapStyle, R.drawable.ic_map,
                        options = container.basemapStyleService.styleNames.toList(),
                        selected = settings.mapStyle,
                        onSelect = mapStore::setMapStyle,
                        syncPath = "app.map.mapStyle",
                    ),
                    menuRow(
                        R.string.settings__mapSettings__style__poiStyle, R.drawable.ic_pin_drop,
                        options = POI_STYLES.map { (id, label) -> id to stringResource(label) },
                        selected = settings.poiStyle,
                        onSelect = mapStore::setPoiStyle,
                        syncPath = "app.map.poiStyle",
                    ).takeIf { engine.follows(MapSwitch.PoiStyle) },
                    SettingsRow(
                        headline = stringResource(R.string.settings__mapSettings__style__imagery__title),
                        supporting = topImagery ?: stringResource(R.string.settings__mapSettings__style__imagery__empty),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_satellite_alt)) },
                        trailing = { SettingsChevron() },
                        onClick = { onNavigate(Route.SatelliteImagery) },
                    ),
                ),
            )
        }
    }
}

private val ShadowMode.label
    get() = when (this) {
        ShadowMode.Off -> R.string.settings__mapSettings__configuration__shadows__values__off
        ShadowMode.Tilted -> R.string.settings__mapSettings__configuration__shadows__values__tilted
        ShadowMode.Always -> R.string.settings__mapSettings__configuration__shadows__values__always
    }

private val ZoomVisibility.label
    get() = when (this) {
        ZoomVisibility.Always -> R.string.settings__mapSettings__controls__visibility__always
        ZoomVisibility.Never -> R.string.settings__mapSettings__controls__visibility__never
    }

@Composable
private fun PointerGesturesItem(selected: PointerGestures, onSelect: (PointerGestures) -> Unit) {
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings__mapSettings__pointer__title))
                SyncScopeToggle("app.map.pointerGestures")
            }
        },
        leadingContent = { Icon(painterResource(R.drawable.ic_touchpad_mouse), contentDescription = null) },
        supportingContent = {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                PointerGestures.entries.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = choice == selected,
                        onClick = { onSelect(choice) },
                        shape = SegmentedButtonDefaults.itemShape(index, PointerGestures.entries.size),
                        label = { Text(stringResource(choice.label)) },
                    )
                }
            }
        },
    )
}

private val PointerGestures.label
    get() = when (this) {
        PointerGestures.Natural -> R.string.settings__mapSettings__pointer__naturalGoogle
        PointerGestures.Classic -> R.string.settings__mapSettings__pointer__classic
    }

private val CompassVisibility.label
    get() = when (this) {
        CompassVisibility.Always -> R.string.settings__mapSettings__controls__visibility__always
        CompassVisibility.WhileRotating -> R.string.settings__mapSettings__controls__visibility__whileRotating
        CompassVisibility.Never -> R.string.settings__mapSettings__controls__visibility__never
    }

private val ColorSchemePreference.icon
    get() = when (this) {
        ColorSchemePreference.Auto -> R.drawable.ic_contrast
        ColorSchemePreference.Light -> R.drawable.ic_light_mode
        ColorSchemePreference.Dark -> R.drawable.ic_dark_mode
    }

@Composable
private fun ColorSchemePreference.label() = stringResource(
    when (this) {
        ColorSchemePreference.Auto -> R.string.settings__appearance__appTheme__theme__values__auto
        ColorSchemePreference.Light -> R.string.settings__appearance__appTheme__theme__values__light
        ColorSchemePreference.Dark -> R.string.settings__appearance__appTheme__theme__values__dark
    },
)

@Composable
private fun AccentChoice.label() = when (this) {
    AccentChoice.Wallpaper -> stringResource(R.string.settings__appearance__appTheme__color__values__wallpaper)
    is AccentChoice.Accent -> t("settings.appearance.appTheme.color.values.${color.id}")
}

@Composable
private fun AccentDot(accent: AccentChoice) {
    val color = when (accent) {
        AccentChoice.Wallpaper -> wallpaperColorScheme(LocalDarkTheme.current).primary
        is AccentChoice.Accent -> accent.color.swatch
    }
    Box(Modifier.size(ACCENT_DOT).background(color, CircleShape))
}

private val ACCENT_DOT = 12.dp
