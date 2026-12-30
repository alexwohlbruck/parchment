package app.parchment.views.settings.pages

import app.parchment.lib.i18n.APP_LANGUAGES
import app.parchment.lib.i18n.setAppLanguage
import app.parchment.lib.i18n.appLocaleTag
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.friends.NotifyOnLookSection
import app.parchment.components.power.BATTERY_SAVER_SECTION
import app.parchment.components.settings.LocationRecordingSection
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.MapSwitch
import app.parchment.lib.map.follows
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.power.strongerSaver
import kotlin.math.roundToInt
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.router.SettingsPreview
import app.parchment.lib.place.FloorNumbering
import app.parchment.stores.HomeSheetStart
import app.parchment.stores.StartupLocation
import app.parchment.stores.UnitSystem

/** Sections in page order, for landing on one from search. */
private val SECTIONS = listOfNotNull("language".takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }, "map-behavior", "location", "location-history", "location-sharing", "floor-numbering", "units", BATTERY_SAVER_SECTION, "home-screen")


@Composable
fun BehaviorPage(route: Route.Behavior, onBack: () -> Unit, onIntegrations: () -> Unit) {
    val container = LocalAppContainer.current
    val mapStore = container.mapStore
    val appStore = container.appStore
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    val units by appStore.unitSystem.collectAsStateWithLifecycle()
    val sheetStart by appStore.homeSheetStart.collectAsStateWithLifecycle()
    val floors by appStore.floorNumbering.collectAsStateWithLifecycle()
    val chooseEngine by container.mapEngineStore.offered.collectAsStateWithLifecycle()
    val engine by container.mapEngineStore.engine.collectAsStateWithLifecycle()
    val target = route.section
    val preview = LocalLaunchOptions.current.settingsPreview

    SettingsPage(stringResource(R.string.settings__behavior__title), onBack, scrollToItem = SECTIONS.indexOf(target).takeIf { it >= 0 }) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) item {
            val context = LocalContext.current
            SettingsSection(
                title = stringResource(R.string.settings__behavior__language__title),
                flash = target == "language",
                rows = listOf(
                    menuRow(
                        R.string.palette__commands__updateLanguage__name, R.drawable.ic_translate,
                        supporting = stringResource(R.string.palette__commands__updateLanguage__description),
                        options = APP_LANGUAGES,
                        selected = appLocaleTag(LocalConfiguration.current.locales[0]),
                        onSelect = { setAppLanguage(context, it) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings__behavior__mapBehavior__title),
                flash = target == "map-behavior",
                rows = listOfNotNull(
                    if (chooseEngine) menuRow(
                        R.string.palette__commands__chooseMapEngine__name, R.drawable.ic_settings,
                        supporting = stringResource(R.string.palette__commands__chooseMapEngine__description),
                        options = MapEngineId.entries.map { it.id to it.label() },
                        selected = engine.id,
                        onSelect = { id -> container.mapEngineStore.choose(MapEngineId.from(id)) },
                    ) else null,
                    menuRow(
                        R.string.palette__commands__mapProjection__name, R.drawable.ic_public,
                        supporting = stringResource(R.string.palette__commands__mapProjection__description),
                        options = MapProjection.entries.map { it.id to it.label() },
                        selected = settings.mapProjection.id,
                        onSelect = { id -> mapStore.update { it.copy(projection = id) } },
                        syncPath = "app.map.projection",
                        syncMenuOpen = preview == SettingsPreview.SyncScopeMenu,
                    ).takeIf { engine.follows(MapSwitch.Projection) },
                    switchRow(
                        R.string.settings__mapSettings__rotation__northUpSnap, R.drawable.ic_explore, settings.northUpSnap,
                        supporting = stringResource(R.string.settings__mapSettings__rotation__northUpSnapDescription),
                        syncPath = "app.map.northUpSnap",
                    ) { on -> mapStore.update { it.copy(northUpSnap = on) } },
                    menuRow(
                        R.string.settings__mapSettings__rotation__gridSnap, R.drawable.ic_grid_view,
                        supporting = stringResource(R.string.settings__mapSettings__rotation__gridSnapDescription),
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
                title = stringResource(R.string.settings__mapSettings__location__title),
                flash = target == "location",
                rows = listOf(
                    menuRow(
                        R.string.settings__mapSettings__location__startupLocation, R.drawable.ic_near_me,
                        supporting = stringResource(R.string.settings__mapSettings__location__startupLocationDescription),
                        options = listOf(StartupLocation.LastVisited, StartupLocation.LocateMe).map { it.id to it.label() },
                        selected = settings.startup.id,
                        onSelect = { id -> mapStore.update { it.copy(startupLocation = id) } },
                        syncPath = "app.map.startupLocation",
                    ),
                    menuRow(
                        R.string.settings__mapSettings__location__locateFlySpeed, R.drawable.ic_speed,
                        options = listOf(LocateFlySpeed.Instant, LocateFlySpeed.Fast, LocateFlySpeed.Normal, LocateFlySpeed.Slow)
                            .map { it.id to it.label() },
                        selected = settings.locateSpeed.id,
                        onSelect = { id -> mapStore.update { it.copy(locateFlySpeed = id) } },
                        syncPath = "app.map.locateFlySpeed",
                    ),
                ),
            )
        }
        item { LocationRecordingSection(flash = target == "location-history", onConnect = onIntegrations) }
        item { NotifyOnLookSection(title = stringResource(R.string.settings__behavior__locationSharing__title)) }
        item {
            SettingsSection(
                title = stringResource(R.string.settings__behavior__floorNumbering__title),
                flash = target == "floor-numbering",
                rows = listOf(
                    menuRow(
                        R.string.settings__behavior__floorNumbering__system, R.drawable.ic_layers,
                        options = FloorNumbering.entries.map { it.id to it.label() },
                        selected = floors.id,
                        onSelect = { id -> FloorNumbering.from(id)?.let(appStore::setFloorNumbering) },
                        syncPath = "app.general.floorNumbering",
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = stringResource(R.string.settings__behavior__units__title),
                flash = target == "units",
                rows = listOf(
                    menuRow(
                        R.string.settings__behavior__units__system, R.drawable.ic_straighten,
                        options = UnitSystem.entries.map { it.id to it.label() },
                        selected = units.id,
                        onSelect = { id -> UnitSystem.from(id)?.let(appStore::setUnitSystem) },
                        syncPath = "account.unitSystem",
                    ),
                ),
            )
        }
        item { BatterySaverSection(flash = target == BATTERY_SAVER_SECTION) }
        item {
            SettingsSection(
                title = stringResource(R.string.settings__behavior__homeScreen__title),
                flash = target == "home-screen",
                rows = listOf(
                    menuRow(
                        R.string.settings__behavior__homeScreen__sheetStart, R.drawable.ic_bottom_panel_open,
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

/** `BehaviorPage.vue`'s battery saver: the level, and turning it on by itself as the battery runs down. */
@Composable
private fun BatterySaverSection(flash: Boolean) {
    val power = LocalAppContainer.current.powerStore
    val choice by power.choice.collectAsStateWithLifecycle()
    val auto by power.auto.collectAsStateWithLifecycle()
    val fromBattery by power.fromBattery.collectAsStateWithLifecycle()
    val battery by power.battery.collectAsStateWithLifecycle()
    val lowBattery = strongerSaver(choice, fromBattery) != choice
    val rows = buildList {
        add(
            menuRow(
                R.string.settings__behavior__batterySaver__level, R.drawable.ic_eco,
                supporting = stringResource(
                    if (lowBattery) R.string.settings__behavior__batterySaver__lowBattery else R.string.settings__behavior__batterySaver__levelDescription,
                ),
                options = PowerSaver.entries.map { it.id to it.label() },
                selected = choice.id,
                onSelect = { id -> PowerSaver.from(id)?.let(power::setChoice) },
            ),
        )
        if (battery != null) {
            add(
                switchRow(
                    R.string.settings__behavior__batterySaver__auto, R.drawable.ic_battery_charging_full, auto.enabled,
                    supporting = stringResource(R.string.settings__behavior__batterySaver__autoDescription),
                ) { on -> power.updateAuto { it.copy(enabled = on) } },
            )
            if (auto.enabled) {
                add(
                    menuRow(
                        R.string.settings__behavior__batterySaver__normalAt, R.drawable.ic_battery_low,
                        options = NORMAL_THRESHOLDS.map { it.toString() to percent(it) },
                        selected = auto.normalAt.toString(),
                        onSelect = { v -> power.updateAuto { it.copy(normalAt = v.toDouble()) } },
                    ),
                )
                add(
                    menuRow(
                        R.string.settings__behavior__batterySaver__extremeAt, R.drawable.ic_battery_very_low,
                        options = EXTREME_THRESHOLDS.map { it.toString() to percent(it) },
                        selected = auto.extremeAt.toString(),
                        onSelect = { v -> power.updateAuto { it.copy(extremeAt = v.toDouble()) } },
                    ),
                )
            }
        }
    }
    SettingsSection(title = stringResource(R.string.settings__behavior__batterySaver__title), flash = flash, rows = rows)
}

private val NORMAL_THRESHOLDS = listOf(0.5, 0.3, 0.2, 0.15)
private val EXTREME_THRESHOLDS = listOf(0.15, 0.1, 0.05)

private fun percent(level: Double) = "${(level * 100).roundToInt()}%"

@Composable
private fun PowerSaver.label() = stringResource(
    when (this) {
        PowerSaver.Off -> R.string.settings__behavior__batterySaver__values__off
        PowerSaver.Normal -> R.string.settings__behavior__batterySaver__values__normal
        PowerSaver.Extreme -> R.string.settings__behavior__batterySaver__values__extreme
    },
)

@Composable
private fun MapEngineId.label() = stringResource(
    when (this) {
        MapEngineId.MapLibre -> R.string.palette__commands__chooseMapEngine__arguments__engine__values__maplibre__name
        MapEngineId.Ressel -> R.string.palette__commands__chooseMapEngine__arguments__engine__values__ressel__name
    },
)

@Composable
private fun MapProjection.label() = stringResource(
    when (this) {
        MapProjection.Globe -> R.string.palette__commands__mapProjection__arguments__projection__values__globe
        MapProjection.Mercator -> R.string.palette__commands__mapProjection__arguments__projection__values__mercator
    },
)

@Composable
private fun GridSnapMode.label() = stringResource(
    when (this) {
        GridSnapMode.Off -> R.string.settings__mapSettings__rotation__gridSnapModeOff
        GridSnapMode.NorthUp -> R.string.settings__mapSettings__rotation__gridSnapModeNorthUp
        GridSnapMode.All -> R.string.settings__mapSettings__rotation__gridSnapModeAll
    },
)

@Composable
private fun StartupLocation.label() = stringResource(
    when (this) {
        StartupLocation.LocateMe -> R.string.settings__mapSettings__location__startup__locateMe
        else -> R.string.settings__mapSettings__location__startup__lastVisited
    },
)

@Composable
private fun LocateFlySpeed.label() = stringResource(
    when (this) {
        LocateFlySpeed.Instant -> R.string.settings__mapSettings__location__speed__instant
        LocateFlySpeed.Fast -> R.string.settings__mapSettings__location__speed__fast
        LocateFlySpeed.Normal -> R.string.settings__mapSettings__location__speed__normal
        LocateFlySpeed.Slow -> R.string.settings__mapSettings__location__speed__slow
    },
)

@Composable
private fun UnitSystem.label() = stringResource(
    when (this) {
        UnitSystem.Metric -> R.string.settings__behavior__units__metric
        UnitSystem.Imperial -> R.string.settings__behavior__units__imperial
    },
)

@Composable
private fun HomeSheetStart.label() = stringResource(
    when (this) {
        HomeSheetStart.Search -> R.string.settings__behavior__homeScreen__search
        HomeSheetStart.Library -> R.string.settings__behavior__homeScreen__library
    },
)

@Composable
private fun FloorNumbering.label() = stringResource(
    when (this) {
        FloorNumbering.ZeroBased -> R.string.settings__behavior__floorNumbering__zeroBased
        FloorNumbering.OneBased -> R.string.settings__behavior__floorNumbering__oneBased
    },
)
