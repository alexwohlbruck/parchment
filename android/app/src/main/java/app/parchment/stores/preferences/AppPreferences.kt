package app.parchment.stores.preferences

import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.map.CompassVisibility
import app.parchment.lib.map.PointerGestures
import app.parchment.lib.map.ZoomVisibility
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.preferences.Validators
import app.parchment.lib.preferences.isBoolean
import app.parchment.lib.preferences.isStringArray
import app.parchment.lib.preferences.oneOf
import app.parchment.lib.preferences.pickKnown
import app.parchment.lib.preferences.pickValid
import app.parchment.services.preferences.PreferencesService
import app.parchment.stores.AppStore
import app.parchment.stores.AuthStore
import app.parchment.stores.ColorSchemePreference
import app.parchment.lib.place.FloorNumbering
import app.parchment.stores.HomeSheetStart
import app.parchment.stores.LayerAppearanceStore
import app.parchment.stores.MapSettings
import app.parchment.stores.MapStore
import app.parchment.stores.StartupLocation
import app.parchment.stores.ThemeStore
import app.parchment.stores.UnitSystem
import app.parchment.stores.identity.IdentityStore
import app.parchment.lib.preferences.RecoverySecurity
import app.parchment.lib.preferences.recoverySecurity
import app.parchment.lib.preferences.toJson
import app.parchment.stores.storedJson
import app.parchment.styles.AccentChoice
import app.parchment.styles.AccentColor
import app.parchment.styles.id
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private const val SAVE_DEBOUNCE_MS = 800L

private const val THEME = "app.theme"
private const val MAP = "app.map"
private const val GENERAL = "app.general"
private const val LAYER_APPEARANCES = "app.layerAppearances"
private const val SECURITY = "app.security"
private const val UNIT_SYSTEM = "account.unitSystem"

private val THEME_FIELDS: Validators = mapOf(
    "accentColor" to oneOf(AccentColor.entries.map { it.id }),
    "colorScheme" to oneOf(ColorSchemePreference.entries.map { it.id }),
)

private val GENERAL_FIELDS: Validators = mapOf(
    "homeSheetStart" to oneOf(HomeSheetStart.entries.map { it.id }),
    "floorNumbering" to oneOf(FloorNumbering.entries.map { it.id }),
)

private val UNIT_SYSTEMS = UnitSystem.entries.map { it.id }

/** Map settings that suit any device (`SyncedMapSettings`); 3D, HD roads and layer visibility stay on it. */
private fun mapFields(styleIds: Collection<String>): Validators = mapOf(
    "basemap" to oneOf(Basemap.entries.map { it.id }),
    "mapStyle" to oneOf(styleIds),
    "poiStyle" to oneOf(listOf("badge", "glyph")),
    "projection" to oneOf(MapProjection.entries.map { it.id }),
    "poiLabels" to isBoolean,
    "roadLabels" to isBoolean,
    "transitLabels" to isBoolean,
    "placeLabels" to isBoolean,
    "indoorMaps" to isBoolean,
    "northUpSnap" to isBoolean,
    "gridSnapMode" to oneOf(GridSnapMode.entries.map { it.id }),
    "pointerGestures" to oneOf(PointerGestures.entries.map { it.id }),
    "locateFlySpeed" to oneOf(LocateFlySpeed.entries.map { it.id }),
    "startupLocation" to oneOf(StartupLocation.entries.map { it.id }),
    "satelliteImagery" to isStringArray,
    "compass" to oneOf(CompassVisibility.entries.map { it.id }),
    "zoom" to oneOf(ZoomVisibility.entries.map { it.id }),
)

/**
 * Settings that follow the account, like the web's `app-preferences.store` and `adoptAccountPreferences`:
 * theme, map, home sheet, layer appearances, the recovery words' state and the unit system. Loads them
 * when a user signs in, when the app returns to the foreground and when another client saves; saves on
 * the app scope so leaving Settings never cancels one.
 */
class AppPreferences(
    private val scope: CoroutineScope,
    private val service: PreferencesService,
    private val auth: AuthStore,
    private val theme: ThemeStore,
    private val map: MapStore,
    private val app: AppStore,
    private val layerAppearances: LayerAppearanceStore,
    private val identity: IdentityStore,
    val deviceOnly: DeviceOnlyStore,
    /** The map styles on offer; asked for at the first sync, since it reads the style manifest. */
    styleIds: () -> Collection<String>,
    /** Sections kept outside the synced ones, such as Ask's, which save themselves. */
    private val onAdopted: (JsonObject) -> Unit = {},
) {
    private val mapValidators by lazy { mapFields(styleIds()) }
    private var saveJob: Job? = null

    val sync = AccountSync(
        sections = listOf(
            SyncedSection(THEME, ::readTheme, ::applyTheme),
            SyncedSection(MAP, { syncedMap(mapValidators, map.settings.value) }, ::applyMap),
            SyncedSection(GENERAL, ::readGeneral, ::applyGeneral),
            SyncedSection(LAYER_APPEARANCES, { JsonObject(layerAppearances.chosen.value.mapValues { JsonPrimitive(it.value) }) }, ::applyLayerAppearances),
            SyncedSection(SECURITY, { identity.state.value.let { RecoverySecurity(it.wordsSavedFor, it.remindAfter) }.toJson() }, ::applySecurity),
            SyncedSection(UNIT_SYSTEM, { JsonPrimitive(app.unitSystem.value.id) }, ::applyUnitSystem),
        ),
        devicePaths = deviceOnly::pathsWithin,
        save = service::save,
        schedule = { flush ->
            saveJob?.cancel()
            // Only the wait is cancelled by a newer change; a save already sent runs to the end.
            saveJob = scope.launch {
                delay(SAVE_DEBOUNCE_MS)
                scope.launch { flush() }
            }
        },
    )

    init {
        watch(theme.colorScheme, THEME)
        watch(theme.accent, THEME)
        watch(map.settings, MAP)
        watch(app.homeSheetStart, GENERAL)
        watch(app.floorNumbering, GENERAL)
        watch(layerAppearances.chosen, LAYER_APPEARANCES)
        watch(app.unitSystem, UNIT_SYSTEM)
        watch(identity.state.map { it.wordsSavedFor to it.remindAfter }.distinctUntilChanged(), SECURITY)
        scope.launch { deviceOnly.keys.collect { sync.devicePathsChanged() } }
        scope.launch {
            auth.me.map { it?.id }.distinctUntilChanged().collect { id ->
                if (id == null) sync.signedOut() else refresh(id)
            }
        }
    }

    /** The app came back to the foreground: send what a failed save left, then take the account's latest. */
    fun foregrounded() {
        val id = auth.me.value?.id ?: return
        if (!sync.linked) return
        scope.launch {
            sync.retry()
            refresh(id)
        }
    }

    /** Another client saved: `preferences:updated`, its `origin` already checked. */
    fun adoptPushed(preferences: JsonObject) {
        if (auth.me.value == null) return
        adopt(preferences)
    }

    /** The socket reconnected, so a push may have been missed. */
    fun refetch() {
        val id = auth.me.value?.id ?: return
        scope.launch { refresh(id) }
    }

    private fun watch(flow: Flow<*>, path: String) {
        scope.launch { flow.collect { sync.changed(path) } }
    }

    private suspend fun refresh(userId: String) {
        val preferences = service.fetch() ?: return
        if (auth.me.value?.id != userId) return
        adopt(preferences)
    }

    private fun adopt(preferences: JsonObject) {
        onAdopted(preferences)
        val app = preferences["app"] as? JsonObject
        sync.adopt(
            mapOf(
                THEME to app?.get("theme"),
                MAP to app?.get("map"),
                GENERAL to app?.get("general"),
                LAYER_APPEARANCES to app?.get("layerAppearances"),
                SECURITY to app?.get("security"),
                UNIT_SYSTEM to preferences["unitSystem"],
            ),
        )
    }

    /** Wallpaper isn't a web accent: while it's chosen, the account's accent is sent back unchanged. */
    private fun readTheme(): JsonObject {
        val accent = when (val choice = theme.accent.value) {
            AccentChoice.Wallpaper -> sync.accountValue(THEME)?.let { (it as? JsonObject)?.get("accentColor") }
            is AccentChoice.Accent -> JsonPrimitive(choice.color.id)
        }
        return JsonObject(listOfNotNull(accent?.let { "accentColor" to it }, "colorScheme" to JsonPrimitive(theme.colorScheme.value.id)).toMap())
    }

    private fun applyTheme(remote: JsonElement?) {
        val valid = pickValid(THEME_FIELDS, remote)
        valid.string("colorScheme")?.let { id -> ColorSchemePreference.entries.find { it.id == id } }?.let(theme::setColorScheme)
        if (theme.accent.value != AccentChoice.Wallpaper) valid.string("accentColor")?.let { theme.setAccent(AccentChoice.parse(it)) }
    }

    /** A projection MapLibre can't draw is dropped (`adoptMap`); the validator only admits the two it can. */
    private fun applyMap(remote: JsonElement?) {
        val valid = pickValid(mapValidators, remote)
        if (valid.isEmpty()) return
        map.update { current -> storedJson.decodeFromJsonElement(MapSettings.serializer(), JsonObject(mapJson(current) + valid)) }
    }

    private fun readGeneral() = JsonObject(
        mapOf("homeSheetStart" to JsonPrimitive(app.homeSheetStart.value.id), "floorNumbering" to JsonPrimitive(app.floorNumbering.value.id)),
    )

    private fun applyGeneral(remote: JsonElement?) {
        val valid = pickValid(GENERAL_FIELDS, remote)
        valid.string("homeSheetStart")?.let(HomeSheetStart::from)?.let(app::setHomeSheetStart)
        valid.string("floorNumbering")?.let(FloorNumbering::from)?.let(app::setFloorNumbering)
    }

    private fun applyLayerAppearances(remote: JsonElement?) {
        val chosen = (remote as? JsonObject ?: return).mapNotNull { (group, id) ->
            (id as? JsonPrimitive)?.takeIf { it.isString }?.let { group to it.content }
        }.toMap()
        layerAppearances.adopt(chosen)
    }

    private fun applySecurity(remote: JsonElement?) {
        val security = recoverySecurity(remote)
        identity.adoptSecurity(security.wordsSavedFor, security.remindAfter)
    }

    private fun applyUnitSystem(remote: JsonElement?) {
        val id = (remote as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return
        if (id in UNIT_SYSTEMS) UnitSystem.from(id)?.let(app::setUnitSystem)
    }
}

private fun mapJson(settings: MapSettings) = storedJson.encodeToJsonElement(MapSettings.serializer(), settings).jsonObject

/** The map section as sent: a setting still unset (the compass) is left for the account to keep. */
internal fun syncedMap(validators: Validators, settings: MapSettings) =
    JsonObject(pickKnown(validators, mapJson(settings)).filterValues { it !is JsonNull })

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
