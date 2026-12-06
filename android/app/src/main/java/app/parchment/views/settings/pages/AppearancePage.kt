package app.parchment.views.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.parchment.components.settings.SettingsSection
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

@Composable
fun AppearancePage(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val themeStore = container.themeStore
    val mapStore = container.mapStore
    val selected by themeStore.colorScheme.collectAsStateWithLifecycle()
    val settings by mapStore.settings.collectAsStateWithLifecycle()

    val accent by themeStore.accent.collectAsStateWithLifecycle()

    SettingsPage(stringResource(R.string.settings_appearance), onBack) {
        item {
            SettingsSection(
                title = stringResource(R.string.settings_appearance_appTheme_title),
                rows = listOf(
                    menuRow(
                        R.string.settings_appearance_appTheme_color_title, R.drawable.ic_palette,
                        options = AccentChoice.entries.map { it.id to it.label() },
                        selected = accent.id,
                        onSelect = { themeStore.setAccent(AccentChoice.parse(it)) },
                        optionIcon = { id -> AccentDot(AccentChoice.parse(id)) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.appearance_theme),
                rows = ColorSchemePreference.entries.map { scheme ->
                    SettingsRow(
                        headline = scheme.label(),
                        leading = { Icon(painterResource(scheme.icon), contentDescription = null) },
                        trailing = { RadioButton(selected = scheme == selected, onClick = null) },
                        onClick = { themeStore.setColorScheme(scheme) },
                    )
                },
            )
        }
        item {
            val experimental = stringResource(R.string.settings_mapSettings_configuration_experimental)
            SettingsSection(
                title = stringResource(R.string.settings_mapSettings_configuration_title),
                rows = listOf(
                    switchRow(R.string.settings_mapSettings_configuration_3dBuildings, R.drawable.ic_domain, settings.buildings3d, onChange = mapStore::setBuildings3d),
                    switchRow(R.string.settings_mapSettings_configuration_3dObjects, R.drawable.ic_park, settings.objects3d) { on ->
                        mapStore.update { it.copy(objects3d = on) }
                    },
                    menuRow(
                        R.string.settings_mapSettings_configuration_shadows_title, R.drawable.ic_light_mode,
                        options = ShadowMode.entries.map { it.id to stringResource(it.label) },
                        selected = settings.shadowMode.id,
                        onSelect = { mapStore.setShadowMode(ShadowMode.from(it)) },
                    ),
                    switchRow(R.string.settings_mapSettings_configuration_3dTerrain, R.drawable.ic_landscape, settings.terrain3d, badge = experimental, onChange = mapStore::setTerrain3d),
                    switchRow(R.string.settings_mapSettings_configuration_hdRoads, R.drawable.ic_add_road, settings.hdRoadsOn, badge = experimental) { on ->
                        mapStore.update { it.copy(hdRoads = on) }
                    },
                    switchRow(
                        R.string.settings_mapSettings_configuration_indoorMaps, R.drawable.ic_door_open, settings.indoorMaps,
                        supporting = stringResource(R.string.settings_mapSettings_configuration_indoorMapsDescription),
                    ) { on -> mapStore.update { it.copy(indoorMaps = on) } },
                    switchRow(R.string.settings_mapSettings_configuration_poiLabels, R.drawable.ic_info, settings.poiLabels) { on ->
                        mapStore.update { it.copy(poiLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_roadLabels, R.drawable.ic_signpost, settings.roadLabels) { on ->
                        mapStore.update { it.copy(roadLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_transitLabels, R.drawable.ic_train, settings.transitLabels) { on ->
                        mapStore.update { it.copy(transitLabels = on) }
                    },
                    switchRow(R.string.settings_mapSettings_configuration_placeLabels, R.drawable.ic_location_on, settings.placeLabels) { on ->
                        mapStore.update { it.copy(placeLabels = on) }
                    },
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings_mapSettings_style_title),
                rows = listOf(
                    menuRow(
                        R.string.settings_mapSettings_style_mapStyle, R.drawable.ic_map,
                        options = container.basemapStyleService.styleNames.toList(),
                        selected = settings.mapStyle,
                        onSelect = mapStore::setMapStyle,
                    ),
                    menuRow(
                        R.string.settings_mapSettings_style_poiStyle, R.drawable.ic_pin_drop,
                        options = POI_STYLES.map { (id, label) -> id to stringResource(label) },
                        selected = settings.poiStyle,
                        onSelect = mapStore::setPoiStyle,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun switchRow(
    title: Int,
    icon: Int,
    checked: Boolean,
    badge: String? = null,
    supporting: String? = null,
    onChange: (Boolean) -> Unit,
) = SettingsRow(
    headline = stringResource(title),
    supporting = supporting,
    badge = badge,
    leading = { Icon(painterResource(icon), contentDescription = null) },
    trailing = { Switch(checked = checked, onCheckedChange = null) },
    onClick = { onChange(!checked) },
)

/** A row whose value opens an exposed dropdown menu of [options], `id to label`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun menuRow(
    title: Int,
    icon: Int,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    optionIcon: (@Composable (String) -> Unit)? = null,
): SettingsRow {
    var expanded by remember { mutableStateOf(false) }
    return SettingsRow(
        headline = stringResource(title),
        leading = { Icon(painterResource(icon), contentDescription = null) },
        onClick = { expanded = true },
        trailing = {
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                Row(
                    Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    optionIcon?.let { Box(Modifier.padding(end = 4.dp)) { it(selected) } }
                    Text(
                        options.find { it.first == selected }?.second.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for ((id, label) in options) {
                        DropdownMenuItem(
                            text = { Text(label) },
                            leadingIcon = optionIcon?.let { { it(id) } },
                            trailingIcon = if (id == selected) {
                                { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                            } else null,
                            onClick = {
                                expanded = false
                                onSelect(id)
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                        )
                    }
                }
            }
        },
    )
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
