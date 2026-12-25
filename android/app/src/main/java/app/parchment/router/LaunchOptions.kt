package app.parchment.router

import android.content.Intent
import androidx.compose.runtime.staticCompositionLocalOf
import app.parchment.BuildConfig
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.map.layers.LayersTab
import app.parchment.components.sheet.SheetDetent
import app.parchment.lib.layers.DRAWABLE_TEMPLATES
import app.parchment.lib.map.MapCamera
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.router.RoutePath
import app.parchment.services.guidance.TransitScenarioKind
import app.parchment.styles.AccentChoice
import app.parchment.types.Coordinates

/** A sign-in state a debug launch can open at, for screenshots. */
enum class SigninPreview { Code, Servers }

/** A Settings menu or dialog a debug launch opens, for screenshots. */
enum class SettingsPreview(val routeName: String) {
    EditName("account-edit-name"),
    PhotoMenu("account-photo-menu"),
    SessionsConfirm("sessions-confirm"),
    GridMenu("behavior-grid-menu"),
    SyncScopeMenu("sync-scope-menu"),
    ExportPrivate("export-private"),
    ImportReading("import-reading"),
    ImportReview("import-review"),
    ImportDone("import-done"),
}

/** How a debug launch overrides 3D terrain: off, or off and on every 4 seconds. */
enum class TerrainPreview { Off, Cycle }

/**
 * Opens the layers sheet at launch on [tab], at full height with [full], with [expand] rows expanded.
 * [allLayers] shows the rows the app can't draw yet. The rest set layer state as a tap would, for
 * screenshots: [layersOn] switches built-in groups on, [appearances] picks theirs, [mapTime] fixes
 * the time (Monday-first day and minutes), and [basemap] picks one.
 */
data class LayersPreview(
    val tab: LayersTab? = null,
    val full: Boolean = false,
    val expand: Set<String> = emptySet(),
    val allLayers: Boolean = false,
    val layersOn: List<String> = emptyList(),
    val appearances: Map<String, String> = emptyMap(),
    val mapTime: Pair<Int, Int>? = null,
    val basemap: Basemap? = null,
)

/**
 * `--es overlays none,transit,-cycling,hybrid,-buildings`: overlays for this launch only, never saved. A bare name means
 * `default:group:<name>`, `-` hides it, `none` hides every drawable group, and a basemap id (or `aerial`) draws that basemap.
 */
data class OverlaysPreview(
    val groups: Map<String, Boolean> = emptyMap(),
    val basemap: Basemap? = null,
    val buildingsOff: Boolean = false,
) {
    companion object {
        fun parse(value: String?): OverlaysPreview {
            val groups = linkedMapOf<String, Boolean>()
            var basemap: Basemap? = null
            var buildingsOff = false
            for (token in value?.split(',')?.map { it.trim() }.orEmpty().filter { it.isNotEmpty() }) {
                val name = token.removePrefix("-")
                val shown = name == token
                when {
                    name == "none" -> DRAWABLE_TEMPLATES.forEach { groups[it] = false }
                    name == "buildings" -> buildingsOff = !shown
                    name == "aerial" -> basemap = Basemap.Satellite
                    Basemap.entries.any { it.id == name } -> basemap = Basemap.from(name)
                    else -> groups[if (':' in name) name else "default:group:$name"] = shown
                }
            }
            return OverlaysPreview(groups, basemap, buildingsOff)
        }
    }
}

/**
 * 13a's debug switches: `--ez realtime-log true` logs the socket, `--ez realtime-throwing-handler true` registers an
 * owner that throws, and `--ez debug-mutations true` registers `debug:echo`, which `--es debug-enqueue <label>` queues.
 */
data class DataLayerDebug(
    val realtimeLog: Boolean = false,
    val throwingHandler: Boolean = false,
    val debugMutations: Boolean = false,
    val enqueueLabel: String? = null,
)

/** Shorthands `--route` keeps from before `--url`, each a web path. */
private val ROUTE_SHORTHANDS = mapOf(
    "settings" to "/settings",
    "appearance" to "/settings/appearance",
    "passkeys" to "/settings/account#passkeys",
    "identity-setup" to "/settings/account",
    "identity-restore" to "/settings/account",
    "identity-words" to "/settings/account",
)

/**
 * Where a debug launch opens, from `--es url <path>` (any web path), `--es route <name>`,
 * `--es sheet peek|half|full`, `--es session-token <token>`, `--es server <url>` and
 * `--es camera <lat>,<lng>,<zoom>[,<bearing>,<pitch>]`, `--ez pitch-cycle true`, `--es terrain off|cycle` and `--es objects off`, and the
 * [LayersPreview] extras `layers <tab>[:full]`, `expand`, `all-layers`, `layer-on`, `layer-appearance <group>=<id>`,
 * `map-time <day>,<minutes>` and `basemap`, `accent <id>`, `time <ISO instant>` for the sun, `search <query>` typed into the
 * search field, `settings-search <query>` and `preview <SettingsPreview>`. Besides `settings`,
 * `appearance` and `passkeys`, `route` takes `signin-code`, `signin-servers`, `account-menu`, `item-icons`, the
 * icon gallery, and `route-bullets`, the bullet gallery.
 */
data class LaunchOptions(
    val route: Route? = null,
    /** The dashboard sheet's detent; null leaves it to the Home screen setting. */
    val sheet: SheetDetent? = null,
    val signin: SigninPreview? = null,
    val accountMenu: Boolean = false,
    /** `--es about home|contributors|open-source` opens About on that page. */
    val about: String? = null,
    val itemIconGallery: Boolean = false,
    val routeBulletGallery: Boolean = false,
    val sessionToken: String? = null,
    /** `--es fixture-seed <64 hex>`: a seed held for this launch with no server check, so library writes seal against a stand-in. */
    val fixtureSeed: ByteArray? = null,
    /** `--es route-import <path>`: a GPX, KML or KMZ file the Routes tab opens as if just picked. */
    val routeImport: String? = null,
    /** `--es onboarding <step id>` opens onboarding on that step, whatever the server says (28a screenshots). */
    val onboarding: app.parchment.lib.onboarding.OnboardingStep? = null,
    val server: String? = null,
    val camera: MapCamera? = null,
    val pitchCycle: Boolean = false,
    val terrain: TerrainPreview? = null,
    /** `--es objects off` opens with 3D objects off. */
    val objectsOff: Boolean = false,
    val layers: LayersPreview = LayersPreview(),
    val overlays: OverlaysPreview = OverlaysPreview(),
    /** `--es imagery default:imagery-google-3d,default:imagery-usgs`: the satellite imagery stack for this launch, never saved. */
    val imagery: List<String>? = null,
    val accent: AccentChoice? = null,
    val dataLayer: DataLayerDebug = DataLayerDebug(),
    /** `identity-setup`, `identity-restore` and `identity-words` open that sheet over Settings → Account. */
    val identityDialog: RecoveryWordsMode? = null,
    /** `--ez allow-screenshots true`: screens that set `FLAG_SECURE` don't, for screenshots. */
    val allowScreenshots: Boolean = false,
    /** A fixed moment for the sun and moon, epoch milliseconds. */
    val time: Long? = null,
    /** A query to type into the search field at launch. */
    val search: String? = null,
    /** Typed into the Settings root's search. */
    val settingsSearch: String? = null,
    val settingsPreview: SettingsPreview? = null,
    /** Guidance drives its route at this many metres a second instead of following the device. */
    val simulateGuidance: Double? = null,
    /** `--es simulate-script pause:15-35,deviate:50-70,end:90`: when the simulator stops, leaves the route or arrives. */
    val simulationScript: String? = null,
    /** `--es transit-scenario missed|station|vehicle|itinerary` stages a transit state for screenshots. */
    val transitScenario: TransitScenarioKind? = null,
    /** `--ez rich-guidance true`: guidance gives premium's rich guidance without the permission. */
    val richGuidance: Boolean = false,
    /** `--es dock-scenario fill`: the first bike share station watched fills up within 15 s. */
    val fillDock: Boolean = false,
    /** `--es frame-stats on` logs the engine's GPU frame stats under `ParchmentFrames`, in debug and profile builds. */
    val frameStats: Boolean = false,
    /** `--es record-camera <filename>` records camera moves as CSV in external files dir. */
    val recordCamera: String? = null,
    /** `--es replay-camera <filename>` replays a recorded camera CSV from external files dir. */
    val replayCamera: String? = null,
    /** `--es context-menu <lat>,<lng>[,pointer]` opens the map's tap-and-hold menu there, as a long press or a right-click would. */
    val contextMenu: ContextMenuPreview? = null,
    /** `--es map-tool measure|radius|isochrone [--es points "<lat>,<lng>;…"] [--es units imperial]` opens a map tool with the points applied as taps. */
    val mapTool: MapToolPreview? = null,
    /** `--ez timeline-fixture true`: Timeline and place visits answer from a fixture day in Philadelphia. */
    val timelineFixture: Boolean = false,
    /** `--ez friends-fixture true`: Lookout, friend and tracker markers and vehicles answer from fixtures. */
    val friendsFixture: Boolean = false,
    /** `--ez admin-fixture true`: a signed-in admin with users, roles, integrations and keys from `AdminFixture` (11c). */
    val adminFixture: Boolean = false,
    /** `--es settings-sheet new-key|invite|edit|create|editor:<integration id>` opens that editor once its page loads. */
    val settingsSheet: String? = null,
    /** `--ez osm-fixture true`: the OpenStreetMap account reads as connected and note and quick edit writes answer locally (26). */
    val osmFixture: Boolean = false,
    /** `--es osm-expand features,all,closed,query:caf,preset:amenity/cafe`: quick edit states for the 26 screenshots. */
    val osmExpand: Set<String> = emptySet(),
    /** `--es ask-fixture <scenario>`: Ask answers from [app.parchment.views.debug.AskFixture]. */
    val askFixture: String? = null,
    /** `--es tile-status-fixture busy|settled|failed`: the dashboard tiles' statuses from a scenario (30). */
    val tileStatusFixture: String? = null,
    /** `--es lookout-tab friends|devices|trackers|invitations` opens Lookout on that tab. */
    val lookoutTab: String? = null,
    /** With the friends fixture, `--es devices-fixture secondary|no-primary` sets the Devices tab's state. */
    val devicesFixture: String? = null,
    /** With the friends fixture, `--ez request-fixture true` shows a friend's page with a request in flight. */
    val requestFixture: Boolean = false,
    /** `--ez offline-fixture-areas true`: Offline maps lists the screenshot areas, with no packs or writes. */
    val offlineFixtureAreas: Boolean = false,
    /** `--ez offline-clear-ambient true`: clears the engine's ambient cache, so only saved areas draw offline. */
    val offlineClearAmbient: Boolean = false,
    /** `--es notification-fixture <name>` posts that live notification from a fixture; `NotificationFixture` lists them. */
    val notificationFixture: String? = null,
    /** `--ez widget-fixture true`: widgets, shortcuts and the tile show fixture places, departures and a trip time. */
    val widgetFixture: Boolean = false,
    /** `--ei frequents-fixture <n>`: the dashboard's frequents row shows the first n of [app.parchment.views.debug.FrequentsFixture]. */
    val frequentsFixture: Int? = null,
    /** `--es watch-fixture <name>`: a fixed context for the paired watch (31). */
    val watchFixture: String? = null,
    /** `--es posture tabletop|book`: a fake hinge across the middle of the window, for an emulator that can't fold (24d). */
    val posture: String? = null,
    /** `--es shell desktop|touch`: forces the desktop sidebar or the touch layout on an expanded window, whatever the input (24g). */
    val shell: String? = null,
    /** `--es sidebar rail|drawer`: the desktop sidebar's starting width, for screenshots. */
    val sidebar: String? = null,
    /** `--es mapillary-graph <url>`: the native test server's stand-in for Mapillary's Graph API. */
    val mapillaryGraph: String? = null,
) {
    companion object {
        fun from(intent: Intent): LaunchOptions {
            if (!BuildConfig.LAUNCH_OPTIONS) return LaunchOptions()
            val sheet = when (intent.getStringExtra("sheet")) {
                "peek" -> SheetDetent.Peek
                "half" -> SheetDetent.Half
                "full" -> SheetDetent.Full
                else -> null
            }
            val routeName = intent.getStringExtra("route")
            val path = intent.getStringExtra("url") ?: ROUTE_SHORTHANDS[routeName]
            return LaunchOptions(
                route = path?.let { RoutePath.parse(it, includeDeveloper = BuildConfig.DEBUG) },
                sheet = sheet,
                signin = when (routeName) {
                    "signin-code" -> SigninPreview.Code
                    "signin-servers" -> SigninPreview.Servers
                    else -> null
                },
                accountMenu = routeName == "account-menu",
                allowScreenshots = intent.getBooleanExtra("allow-screenshots", false),
                identityDialog = when (routeName) {
                    "identity-setup" -> RecoveryWordsMode.Setup
                    "identity-restore" -> RecoveryWordsMode.Import
                    "identity-words" -> RecoveryWordsMode.View
                    else -> null
                },
                itemIconGallery = routeName == "item-icons",
                routeBulletGallery = routeName == "route-bullets",
                about = intent.getStringExtra("about"),
                sessionToken = intent.getStringExtra("session-token"),
                fixtureSeed = intent.getStringExtra("fixture-seed")?.takeIf { it.length == 64 }
                    ?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray(),
                routeImport = intent.getStringExtra("route-import"),
                onboarding = app.parchment.lib.onboarding.OnboardingStep.fromId(intent.getStringExtra("onboarding")),
                server = intent.getStringExtra("server"),
                camera = intent.getStringExtra("camera")?.let(MapCamera::parse),
                pitchCycle = intent.getBooleanExtra("pitch-cycle", false),
                terrain = when (intent.getStringExtra("terrain")) {
                    "off" -> TerrainPreview.Off
                    "cycle" -> TerrainPreview.Cycle
                    else -> null
                },
                objectsOff = intent.getStringExtra("objects") == "off",
                layers = layersPreview(intent),
                overlays = OverlaysPreview.parse(intent.getStringExtra("overlays")),
                imagery = intent.getStringExtra("imagery")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() },
                accent = intent.getStringExtra("accent")?.let(AccentChoice::parse),
                dataLayer = DataLayerDebug(
                    realtimeLog = intent.getBooleanExtra("realtime-log", false),
                    throwingHandler = intent.getBooleanExtra("realtime-throwing-handler", false),
                    debugMutations = intent.getBooleanExtra("debug-mutations", false),
                    enqueueLabel = intent.getStringExtra("debug-enqueue"),
                ),
                time = intent.getStringExtra("time")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() },
                search = intent.getStringExtra("search"),
                settingsSearch = intent.getStringExtra("settings-search"),
                settingsPreview = SettingsPreview.entries.find { it.routeName == intent.getStringExtra("preview") },
                simulateGuidance = intent.getStringExtra("simulate")?.toDoubleOrNull(),
                simulationScript = intent.getStringExtra("simulate-script"),
                transitScenario = TransitScenarioKind.entries.find { it.id == intent.getStringExtra("transit-scenario") },
                richGuidance = intent.getBooleanExtra("rich-guidance", false),
                fillDock = intent.getStringExtra("dock-scenario") == "fill",
                frameStats = intent.getStringExtra("frame-stats") == "on",
                recordCamera = intent.getStringExtra("record-camera"),
                replayCamera = intent.getStringExtra("replay-camera"),
                contextMenu = ContextMenuPreview.parse(intent.getStringExtra("context-menu")),
                mapTool = MapToolPreview.parse(intent.getStringExtra("map-tool"), intent.getStringExtra("points"), intent.getStringExtra("placement")),
                timelineFixture = intent.getBooleanExtra("timeline-fixture", false),
                friendsFixture = intent.getBooleanExtra("friends-fixture", false),
                adminFixture = intent.getBooleanExtra("admin-fixture", false),
                settingsSheet = intent.getStringExtra("settings-sheet"),
                osmFixture = intent.getBooleanExtra("osm-fixture", false),
                osmExpand = intent.list("osm-expand").toSet(),
                askFixture = intent.getStringExtra("ask-fixture"),
                tileStatusFixture = intent.getStringExtra("tile-status-fixture"),
                notificationFixture = intent.getStringExtra("notification-fixture"),
                widgetFixture = intent.getBooleanExtra("widget-fixture", false),
                frequentsFixture = intent.getIntExtra("frequents-fixture", -1).takeIf { it >= 0 },
                watchFixture = intent.getStringExtra("watch-fixture"),
                posture = intent.getStringExtra("posture"),
                shell = intent.getStringExtra("shell"),
                sidebar = intent.getStringExtra("sidebar"),
                mapillaryGraph = intent.getStringExtra("mapillary-graph"),
                lookoutTab = intent.getStringExtra("lookout-tab"),
                devicesFixture = intent.getStringExtra("devices-fixture"),
                requestFixture = intent.getBooleanExtra("request-fixture", false),
                offlineFixtureAreas = intent.getBooleanExtra("offline-fixture-areas", false),
                offlineClearAmbient = intent.getBooleanExtra("offline-clear-ambient", false),
            )
        }
    }
}

/** A map tool a debug launch opens, the points it taps in order, and whether a mouse opened it. */
data class MapToolPreview(val tool: String, val points: List<Coordinates>, val pointer: Boolean) {
    companion object {
        fun parse(tool: String?, points: String?, placement: String?): MapToolPreview? {
            tool ?: return null
            val parsed = points?.split(';')?.mapNotNull { pair ->
                val (lat, lng) = pair.split(',').map { it.trim().toDoubleOrNull() ?: return@mapNotNull null }.takeIf { it.size == 2 } ?: return@mapNotNull null
                Coordinates(lat, lng)
            }.orEmpty()
            return MapToolPreview(tool, parsed, placement == "tap")
        }
    }
}

/** Where a debug launch opens the map's menu, and whether as the pointer menu. */
data class ContextMenuPreview(val point: Coordinates, val pointer: Boolean) {
    companion object {
        fun parse(value: String?): ContextMenuPreview? {
            val parts = value?.split(',')?.map { it.trim() } ?: return null
            val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
            val lng = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
            return ContextMenuPreview(Coordinates(lat, lng), parts.getOrNull(2) == "pointer")
        }
    }
}

private fun Intent.list(name: String) = getStringExtra(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

private fun layersPreview(intent: Intent): LayersPreview {
    val (tab, detent) = intent.getStringExtra("layers")?.split(':').orEmpty().let { it.getOrNull(0) to it.getOrNull(1) }
    return LayersPreview(
        tab = LayersTab.entries.find { it.name.equals(tab, ignoreCase = true) },
        full = detent == "full",
        expand = intent.list("expand").toSet(),
        allLayers = intent.getBooleanExtra("all-layers", false),
        layersOn = intent.list("layer-on"),
        appearances = intent.list("layer-appearance").mapNotNull { pair ->
            pair.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] }
        }.toMap(),
        mapTime = intent.list("map-time").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { it[0] to it[1] },
        basemap = intent.getStringExtra("basemap")?.let(Basemap::from),
    )
}

val LocalLaunchOptions = staticCompositionLocalOf { LaunchOptions() }

/** The value after `<name>:` in `osm-expand`. */
fun LaunchOptions.osmExpandValue(name: String): String? = osmExpand.firstOrNull { it.startsWith("$name:") }?.removePrefix("$name:")
