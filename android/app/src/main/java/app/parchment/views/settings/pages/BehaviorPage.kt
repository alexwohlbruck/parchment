package app.parchment.views.settings.pages

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.router.SettingsPreview
import app.parchment.stores.HomeSheetStart
import app.parchment.stores.StartupLocation
import app.parchment.stores.UnitSystem

/** Sections in page order, for landing on one from search. */
private val SECTIONS = listOfNotNull("language".takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }, "map-behavior", "location", "units", "home-screen")

/** The app's languages, by their own names. */
private val LANGUAGES = listOf("en-US" to "English", "es-ES" to "Español")

@Composable
fun BehaviorPage(route: Route.Behavior, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val mapStore = container.mapStore
    val appStore = container.appStore
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    val units by appStore.unitSystem.collectAsStateWithLifecycle()
    val sheetStart by appStore.homeSheetStart.collectAsStateWithLifecycle()
    val target = route.section
    val preview = LocalLaunchOptions.current.settingsPreview

    SettingsPage(stringResource(R.string.settings_behavior_title), onBack, scrollToItem = SECTIONS.indexOf(target).takeIf { it >= 0 }) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) item {
            val context = LocalContext.current
            SettingsSection(
                title = stringResource(R.string.settings_behavior_language_title),
                flash = target == "language",
                rows = listOf(
                    menuRow(
                        R.string.palette_commands_updateLanguage_name, R.drawable.ic_translate,
                        supporting = stringResource(R.string.palette_commands_updateLanguage_description),
                        options = LANGUAGES,
                        selected = appLanguage(),
                        onSelect = { setAppLanguage(context, it) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings_behavior_mapBehavior_title),
                flash = target == "map-behavior",
                rows = listOf(
                    menuRow(
                        R.string.palette_commands_mapProjection_name, R.drawable.ic_public,
                        supporting = stringResource(R.string.palette_commands_mapProjection_description),
                        options = MapProjection.entries.map { it.id to it.label() },
                        selected = settings.mapProjection.id,
                        onSelect = { id -> mapStore.update { it.copy(projection = id) } },
                        syncPath = "app.map.projection",
                        syncMenuOpen = preview == SettingsPreview.SyncScopeMenu,
                    ),
                    switchRow(
                        R.string.settings_mapSettings_rotation_northUpSnap, R.drawable.ic_explore, settings.northUpSnap,
                        supporting = stringResource(R.string.settings_mapSettings_rotation_northUpSnapDescription),
                        syncPath = "app.map.northUpSnap",
                    ) { on -> mapStore.update { it.copy(northUpSnap = on) } },
                    menuRow(
                        R.string.settings_mapSettings_rotation_gridSnap, R.drawable.ic_grid_view,
                        supporting = stringResource(R.string.settings_mapSettings_rotation_gridSnapDescription),
                        options = listOf(GridSnapMode.Off, GridSnapMode.NorthUp, GridSnapMode.All).map { it.id to it.label() },
                        selected = settings.gridSnap.id,
                        onSelect = { id -> mapStore.update { it.copy(gridSnapMode = id) } },
                        syncPath = "app.map.gridSnapMode",
                        initiallyExpanded = preview == SettingsPreview.GridMenu,
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings_mapSettings_location_title),
                flash = target == "location",
                rows = listOf(
                    menuRow(
                        R.string.settings_mapSettings_location_startupLocation, R.drawable.ic_near_me,
                        supporting = stringResource(R.string.settings_mapSettings_location_startupLocationDescription),
                        options = listOf(StartupLocation.LastVisited, StartupLocation.LocateMe).map { it.id to it.label() },
                        selected = settings.startup.id,
                        onSelect = { id -> mapStore.update { it.copy(startupLocation = id) } },
                        syncPath = "app.map.startupLocation",
                    ),
                    menuRow(
                        R.string.settings_mapSettings_location_locateFlySpeed, R.drawable.ic_speed,
                        options = listOf(LocateFlySpeed.Instant, LocateFlySpeed.Fast, LocateFlySpeed.Normal, LocateFlySpeed.Slow)
                            .map { it.id to it.label() },
                        selected = settings.locateSpeed.id,
                        onSelect = { id -> mapStore.update { it.copy(locateFlySpeed = id) } },
                        syncPath = "app.map.locateFlySpeed",
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings_behavior_units_title),
                flash = target == "units",
                rows = listOf(
                    menuRow(
                        R.string.settings_behavior_units_system, R.drawable.ic_straighten,
                        options = UnitSystem.entries.map { it.id to it.label() },
                        selected = units.id,
                        onSelect = { id -> UnitSystem.from(id)?.let(appStore::setUnitSystem) },
                        syncPath = "account.unitSystem",
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings_behavior_homeScreen_title),
                flash = target == "home-screen",
                rows = listOf(
                    menuRow(
                        R.string.settings_behavior_homeScreen_sheetStart, R.drawable.ic_bottom_panel_open,
                        options = HomeSheetStart.entries.map { it.id to it.label() },
                        selected = sheetStart.id,
                        onSelect = { id -> HomeSheetStart.from(id)?.let(appStore::setHomeSheetStart) },
                        syncPath = "app.general.homeSheetStart",
                    ),
                ),
            )
        }
    }
}

/** The language the app is showing: its per-app language, else the system's. */
@Composable
private fun appLanguage(): String {
    val locale = LocalConfiguration.current.locales[0]
    return LANGUAGES.firstOrNull { (tag) -> tag.substringBefore('-') == locale.language }?.first ?: LANGUAGES.first().first
}

/** The per-app language, which the system's own page shows too. The activity takes the change in place. */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun setAppLanguage(context: android.content.Context, tag: String) {
    context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
}

@Composable
private fun MapProjection.label() = stringResource(
    when (this) {
        MapProjection.Globe -> R.string.palette_commands_mapProjection_arguments_projection_values_globe
        MapProjection.Mercator -> R.string.palette_commands_mapProjection_arguments_projection_values_mercator
    },
)

@Composable
private fun GridSnapMode.label() = stringResource(
    when (this) {
        GridSnapMode.Off -> R.string.settings_mapSettings_rotation_gridSnapModeOff
        GridSnapMode.NorthUp -> R.string.settings_mapSettings_rotation_gridSnapModeNorthUp
        GridSnapMode.All -> R.string.settings_mapSettings_rotation_gridSnapModeAll
    },
)

@Composable
private fun StartupLocation.label() = stringResource(
    when (this) {
        StartupLocation.LocateMe -> R.string.settings_mapSettings_location_startup_locateMe
        else -> R.string.settings_mapSettings_location_startup_lastVisited
    },
)

@Composable
private fun LocateFlySpeed.label() = stringResource(
    when (this) {
        LocateFlySpeed.Instant -> R.string.settings_mapSettings_location_speed_instant
        LocateFlySpeed.Fast -> R.string.settings_mapSettings_location_speed_fast
        LocateFlySpeed.Normal -> R.string.settings_mapSettings_location_speed_normal
        LocateFlySpeed.Slow -> R.string.settings_mapSettings_location_speed_slow
    },
)

@Composable
private fun UnitSystem.label() = stringResource(
    when (this) {
        UnitSystem.Metric -> R.string.settings_behavior_units_metric
        UnitSystem.Imperial -> R.string.settings_behavior_units_imperial
    },
)

@Composable
private fun HomeSheetStart.label() = stringResource(
    when (this) {
        HomeSheetStart.Search -> R.string.settings_behavior_homeScreen_search
        HomeSheetStart.Library -> R.string.settings_behavior_homeScreen_library
    },
)
