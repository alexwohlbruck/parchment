package app.parchment.views.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.map.ShadowMode
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SyncScopeToggle
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.router.Route
import app.parchment.components.map.layers.webString
import app.parchment.stores.ColorSchemePreference
import app.parchment.styles.AccentChoice
import app.parchment.styles.LocalDarkTheme
import app.parchment.styles.id
import app.parchment.styles.swatch
import app.parchment.styles.wallpaperColorScheme

private val POI_STYLES = listOf(
    "badge" to R.string.settings_mapSettings_style_poiStyleBadge,
    "glyph" to R.string.settings_mapSettings_style_poiStyleGlyph,
)

/** Sections in page order, for landing on one from search. */
private val SECTIONS = listOf("app-theme", "theme", "configuration", "style")

@Composable
fun AppearancePage(route: Route.Appearance, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val themeStore = container.themeStore
    val mapStore = container.mapStore
    val selected by themeStore.colorScheme.collectAsStateWithLifecycle()
    val settings by mapStore.settings.collectAsStateWithLifecycle()

    val accent by themeStore.accent.collectAsStateWithLifecycle()

    val target = route.section
    SettingsPage(stringResource(R.string.settings_appearance), onBack, scrollToItem = SECTIONS.indexOf(target).takeIf { it >= 0 }) {
        item {
            SettingsSection(
                flash = target == "app-theme",
                title = stringResource(R.string.settings_appearance_appTheme_title),
                rows = listOf(
                    menuRow(
                        R.string.settings_appearance_appTheme_color_title, R.drawable.ic_palette,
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
                title = stringResource(R.string.appearance_theme),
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
            val experimental = stringResource(R.string.settings_mapSettings_configuration_experimental)
            SettingsSection(
                flash = target == "configuration",
                title = stringResource(R.string.settings_mapSettings_configuration_title),
                rows = listOf(
                    switchRow(R.string.settings_mapSettings_configuration_3dBuildings, R.drawable.ic_domain, settings.buildings3d, onChange = mapStore::setBuildings3d),
                    switchRow(R.string.settings_mapSettings_configuration_3dObjects, R.drawable.ic_park, settings.objects3d) { on ->
                        mapStore.update { it.copy(objects3d = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_season_toggle, R.drawable.ic_eco, settings.seasons) { on ->
                        mapStore.update { it.copy(seasons = on) }
                    },
                    menuRow(
                        R.string.settings_mapSettings_configuration_shadows_title, R.drawable.ic_light_mode,
                        options = ShadowMode.entries.map { it.id to stringResource(it.label) },
                        selected = settings.shadowMode.id,
                        onSelect = { mapStore.setShadowMode(ShadowMode.from(it)) },
                    ),
                    switchRow(R.string.settings_mapSettings_configuration_3dTerrain, R.drawable.ic_landscape, settings.terrain3d, supporting = experimental, onChange = mapStore::setTerrain3d),
                    switchRow(R.string.settings_mapSettings_configuration_hdRoads, R.drawable.ic_add_road, settings.hdRoadsOn, supporting = experimental) { on ->
                        mapStore.update { it.copy(hdRoads = on) }
                    },
                    switchRow(
                        R.string.settings_mapSettings_configuration_indoorMaps, R.drawable.ic_door_open, settings.indoorMaps, syncPath = "app.map.indoorMaps",
                        supporting = stringResource(R.string.settings_mapSettings_configuration_indoorMapsDescription),
                    ) { on -> mapStore.update { it.copy(indoorMaps = on) } },
                    switchRow(R.string.settings_mapSettings_configuration_poiLabels, R.drawable.ic_info, settings.poiLabels, syncPath = "app.map.poiLabels") { on ->
                        mapStore.update { it.copy(poiLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_roadLabels, R.drawable.ic_signpost, settings.roadLabels, syncPath = "app.map.roadLabels") { on ->
                        mapStore.update { it.copy(roadLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_transitLabels, R.drawable.ic_train, settings.transitLabels, syncPath = "app.map.transitLabels") { on ->
                        mapStore.update { it.copy(transitLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_placeLabels, R.drawable.ic_location_on, settings.placeLabels, syncPath = "app.map.placeLabels") { on ->
                        mapStore.update { it.copy(placeLabels = on) }
                    },
                ),
            )
        }
        item {
            SettingsSection(
                flash = target == "style",
                title = stringResource(R.string.settings_mapSettings_style_title),
                rows = listOf(
                    menuRow(
                        R.string.settings_mapSettings_style_mapStyle, R.drawable.ic_map,
                        options = container.basemapStyleService.styleNames.toList(),
                        selected = settings.mapStyle,
                        onSelect = mapStore::setMapStyle,
                        syncPath = "app.map.mapStyle",
                    ),
                    menuRow(
                        R.string.settings_mapSettings_style_poiStyle, R.drawable.ic_pin_drop,
                        options = POI_STYLES.map { (id, label) -> id to stringResource(label) },
                        selected = settings.poiStyle,
                        onSelect = mapStore::setPoiStyle,
                        syncPath = "app.map.poiStyle",
                    ),
                ),
            )
        }
    }
}

private val ShadowMode.label
    get() = when (this) {
        ShadowMode.Off -> R.string.settings_mapSettings_configuration_shadows_values_off
        ShadowMode.Tilted -> R.string.settings_mapSettings_configuration_shadows_values_tilted
        ShadowMode.Always -> R.string.settings_mapSettings_configuration_shadows_values_always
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
        ColorSchemePreference.Auto -> R.string.appearance_theme_auto
        ColorSchemePreference.Light -> R.string.appearance_theme_light
        ColorSchemePreference.Dark -> R.string.appearance_theme_dark
    },
)

@Composable
private fun AccentChoice.label() = when (this) {
    AccentChoice.Wallpaper -> stringResource(R.string.settings_appearance_app_theme_color_wallpaper)
    is AccentChoice.Accent -> webString("settings.appearance.appTheme.color.values.${color.id}")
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
