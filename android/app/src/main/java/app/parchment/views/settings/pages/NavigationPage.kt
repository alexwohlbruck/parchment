package app.parchment.views.settings.pages

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.preferences.PreferenceLayout
import app.parchment.components.directions.preferences.modeSection
import app.parchment.components.directions.preferences.routingRows
import app.parchment.components.directions.preferences.sliderRow
import app.parchment.components.guidance.VehiclePickerSheet
import app.parchment.components.guidance.rememberLiveUpdatesRow
import app.parchment.components.guidance.VehicleSwatch
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.components.speech.VoicePickerSheet
import app.parchment.components.ui.LucideIcon
import app.parchment.components.vehicles.VEHICLES_SECTION
import app.parchment.components.vehicles.VehicleSettingsSection
import androidx.compose.foundation.layout.Column
import app.parchment.lib.directions.DEFAULT_TRIP_SORT
import app.parchment.lib.directions.PreferenceSection
import app.parchment.lib.directions.TRIP_SORTS
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.directions.jsNumber
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.PUCK_MODES
import app.parchment.lib.guidance.SpeedDisplay
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.guidance.withVehicle
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.appLocaleTag
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.preferences.ROUTING_MODES
import app.parchment.lib.preferences.TRIP_MODE_TOKENS
import app.parchment.lib.speech.DeviceVoice
import app.parchment.lib.speech.VoiceSource
import app.parchment.lib.speech.rankedVoices
import app.parchment.lib.speech.voiceSource
import app.parchment.router.Route
import app.parchment.types.PermissionId
import app.parchment.services.speech.SpeechOptions
import app.parchment.services.speech.SpeechVoice
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Sections in page order, for landing on one from search. */
private val SECTIONS = listOf("modes", "trip-preference", "routing") + ROUTING_MODES.map { "routing-$it" } + listOf(VEHICLES_SECTION, "guidance", "location-marker", "voice")

private val LISTED_MODES = TRIP_MODE_TOKENS - "rideshare"
private val CAMERA_MODES = listOf(CameraMode.Follow3d, CameraMode.HeadingUp, CameraMode.NorthUp)
private val SPEECH_RATES = listOf(0.75, 1.0, 1.15, 1.25, 1.5)

/** Settings → Navigation (`NavigationPage.vue`): modes, trip order, routing in general and per mode, turn-by-turn and voice. */
@Composable
fun NavigationPage(route: Route.NavigationSettings, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.navigationPreferencesStore
    val watches by container.watchLink.watches.collectAsState()
    val keysOnWatch by container.watchKeys.enabled.collectAsState()
    val excluded by store.excludedModes.collectAsStateWithLifecycle()
    val sort by store.sortPreference.collectAsStateWithLifecycle()
    val guidance by store.guidance.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val t = rememberTranslate()
    val target = route.section
    val liveUpdates = rememberLiveUpdatesRow(t)
    LaunchedEffect(Unit) { container.routingEnginesStore.refresh() }

    SettingsPage(t("settings.navigation.title"), onBack, scrollToItem = SECTIONS.indexOf(target).takeIf { it >= 0 }) {
        item {
            SettingsSection(
                title = t("settings.navigation.modes.title"),
                footer = t("settings.navigation.modes.description"),
                flash = target == "modes",
                rows = LISTED_MODES.map { token ->
                    switchRow(t("directions.tripModes.$token"), { LucideIcon(getModeIcon(token), 20.dp) }, token !in excluded) {
                        store.setModeEnabled(token, it)
                    }
                },
            )
        }
        item {
            SettingsSection(
                title = t("settings.navigation.tripPreference.title"),
                flash = target == "trip-preference",
                rows = listOf(
                    menuRow(
                        t("settings.navigation.tripPreference.rankBy"), { LucideIcon("ArrowDownWideNarrow", 20.dp) },
                        supporting = t("settings.navigation.tripPreference.rankByDescription"),
                        options = TRIP_SORTS.map { it to t("directions.sort.$it") },
                        selected = sort ?: DEFAULT_TRIP_SORT,
                        onSelect = { store.setSortPreference(it.takeUnless { sort -> sort == DEFAULT_TRIP_SORT }) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                routingRows(PreferenceSection.General, PreferenceLayout.Settings),
                title = t("settings.navigation.routing.title"),
                flash = target == "routing",
            )
        }
        ROUTING_MODES.forEach { mode ->
            item(key = "routing-$mode") {
                SettingsSection(
                    routingRows(modeSection(mode), PreferenceLayout.Settings),
                    title = t("settings.navigation.routing.modes.$mode"),
                    flash = target == "routing-$mode",
                )
            }
        }
        item(key = VEHICLES_SECTION) { Column { VehicleSettingsSection(flash = target == VEHICLES_SECTION) } }
        item {
            SettingsSection(
                title = t("guidance.settings.title"),
                flash = target == "guidance",
                rows = listOf(
                    menuRow(
                        t("guidance.settings.cameraMode"), { LucideIcon("Camera", 20.dp) },
                        options = CAMERA_MODES.map { it.id to t("guidance.camera.modes.${it.id}") },
                        selected = guidance.cameraMode.id,
                        onSelect = { id -> CameraMode.of(id)?.let { mode -> store.updateGuidance { it.copy(cameraMode = mode) } } },
                    ),
                    menuRow(
                        t("guidance.settings.bearingMode"), { LucideIcon("ScanEye", 20.dp) },
                        options = listOf(BearingMode.LookAhead, BearingMode.Straight).map { it.id to t("guidance.camera.bearing.${it.id}") },
                        selected = guidance.bearingMode.id,
                        onSelect = { id -> BearingMode.entries.firstOrNull { it.id == id }?.let { mode -> store.updateGuidance { it.copy(bearingMode = mode) } } },
                    ),
                    menuRow(
                        t("guidance.settings.speedDisplay"), { LucideIcon("Gauge", 20.dp) },
                        supporting = t("guidance.settings.speedDisplayDescription"),
                        options = SpeedDisplay.entries.map { it.id to t("guidance.speed.displays.${it.id}") },
                        selected = guidance.speedDisplay.id,
                        onSelect = { id -> SpeedDisplay.of(id)?.let { display -> store.updateGuidance { it.copy(speedDisplay = display) } } },
                    ),
                ) + listOfNotNull(
                    if (PermissionId.PREMIUM_NAVIGATION.id in permissions) switchRow(
                        t("guidance.settings.autoSwitchDocks"), { LucideIcon("Bike", 20.dp) }, guidance.autoSwitchDocks,
                        supporting = t("guidance.settings.autoSwitchDocksDescription"),
                    ) { on -> store.updateGuidance { it.copy(autoSwitchDocks = on) } } else null,
                    if (watches.isNotEmpty()) switchRow(
                        t("watch.settings.haptics"), { LucideIcon("Watch", 20.dp) }, guidance.watchHaptics,
                    ) { on -> store.updateGuidance { it.copy(watchHaptics = on) } } else null,
                    if (watches.isNotEmpty()) switchRow(
                        t("watch.keys.toggle"), { LucideIcon("Lock", 20.dp) }, keysOnWatch, supporting = t("watch.keys.detail"),
                    ) { on -> container.watchKeys.setEnabled(on) } else null,
                    liveUpdates,
                ),
            )
        }
        item { MarkerSection(t, flash = target == "location-marker") }
        item { VoiceSection(t, flash = target == "voice") }
    }
}

/** Location marker (`MarkerSetting.vue`): one row per mode, each opening the picker for its model and colour. */
@Composable
private fun MarkerSection(t: Translate, flash: Boolean) {
    val store = LocalAppContainer.current.navigationPreferencesStore
    val guidance by store.guidance.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<String?>(null) }
    SettingsSection(
        title = t("guidance.vehicle.title"),
        footer = t("guidance.vehicle.description"),
        flash = flash,
        rows = PUCK_MODES.map { mode ->
            val choice = vehicleChoice(guidance.vehicle, mode)
            SettingsRow(
                headline = t("guidance.vehicle.modes.$mode"),
                supporting = t("guidance.vehicle.indicators.${choice.indicator.id}"),
                leading = { VehicleSwatch(choice) },
                trailing = { SettingsChevron() },
                onClick = { picking = mode },
            )
        },
    )
    picking?.let { mode ->
        VehiclePickerSheet(
            mode = mode,
            choice = vehicleChoice(guidance.vehicle, mode),
            onPick = { indicator, color -> store.updateGuidance { it.copy(vehicle = withVehicle(it.vehicle, mode, indicator, color)) } },
            onDismiss = { picking = null },
        )
    }
}

/** The web's `SpeechSettings` with adaptive speech: the voice, how fast it reads, and a sample to hear both. */
@Composable
private fun VoiceSection(t: Translate, flash: Boolean) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val store = container.navigationPreferencesStore
    val speech by store.speech.collectAsStateWithLifecycle()
    val guidance by store.guidance.collectAsStateWithLifecycle()
    val deviceChoices by store.deviceVoices.collectAsStateWithLifecycle()
    val locale = appLocaleTag(LocalConfiguration.current.locales[0])
    var catalog by remember { mutableStateOf<List<SpeechVoice>?>(null) }
    var deviceVoices by remember { mutableStateOf<List<DeviceVoice>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { catalog = runCatching { container.speechService.catalog().voices }.getOrNull() }
    LifecycleResumeEffect(locale) {
        val job = scope.launch { deviceVoices = container.speechService.deviceVoices(locale) }
        onPauseOrDispose { job.cancel() }
    }
    val online = catalog.orEmpty().filter { it.language.substringBefore('-') == locale.substringBefore('-') }
    val deviceChoice = deviceChoices[locale]
    val selected = when {
        deviceChoice != null -> VoiceSource.Device(deviceChoice)
        speech.voice(locale) != null -> VoiceSource.Cloud(speech.voice(locale))
        else -> null
    }
    val sample = t("guidance.settings.speechSample")
    val preview = { source: VoiceSource? ->
        val chosen = source ?: voiceSource(deviceVoices, locale, null, null)
        val options = SpeechOptions(locale, (chosen as? VoiceSource.Cloud)?.id, speech.rate, urgent = true, deviceVoice = (chosen as? VoiceSource.Device)?.id)
        container.speechService.speak(sample, options)
    }
    val selectedName = when (selected) {
        is VoiceSource.Device -> rankedVoices(deviceVoices, locale).indexOfFirst { it.id == selected.id }
            .takeIf { it >= 0 }?.let { t("guidance.settings.voice.numbered", mapOf("number" to (it + 1).toString())) }
        is VoiceSource.Cloud -> online.firstOrNull { it.id == selected.id }?.name
        null -> null
    } ?: t("guidance.settings.speechAutomatic")

    SettingsSection(
        title = t("guidance.settings.voiceTitle"),
        flash = flash,
        rows = listOf(
            voiceRow(t, selectedName) { picking = true },
            sliderRow(
                t("guidance.settings.speechRate"), { LucideIcon("AudioLines", 20.dp) },
                t("guidance.settings.speechRateDescription"),
                value = SPEECH_RATES.indices.minBy { abs(SPEECH_RATES[it] - speech.rate) }.toDouble(),
                range = 0.0..(SPEECH_RATES.size - 1).toDouble(),
                step = 1.0,
                hint = { "${jsNumber(SPEECH_RATES[it.toInt()])}×" },
                trailingAction = {
                    FilledTonalButton(onClick = { preview(selected) }, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text(t("guidance.settings.speechPreview"), style = MaterialTheme.typography.labelLarge)
                    }
                },
            ) { index -> store.updateSpeech { it.copy(rate = SPEECH_RATES[index.toInt()]) } },
            switchRow(
                t("guidance.settings.adaptiveSpeech"), { LucideIcon("FastForward", 20.dp) }, guidance.adaptiveSpeech,
                supporting = t("guidance.settings.adaptiveSpeechDescription"),
            ) { on -> store.updateGuidance { it.copy(adaptiveSpeech = on) } },
        ),
    )

    if (picking) {
        VoicePickerSheet(
            locale = locale,
            deviceVoices = deviceVoices,
            onlineVoices = online,
            selected = selected,
            onSelect = { source ->
                store.setVoice(locale, device = (source as? VoiceSource.Device)?.id, cloud = (source as? VoiceSource.Cloud)?.id)
            },
            onPreview = preview,
            onGetMore = { runCatching { context.startActivity(container.speechService.installVoicesIntent()) } },
            onDismiss = { picking = false },
        )
    }
}

private fun voiceRow(t: Translate, name: String, onPick: () -> Unit) = SettingsRow(
    headline = t("guidance.settings.speechVoice"),
    leading = { LucideIcon("Volume2", 20.dp) },
    trailing = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
            SettingsChevron()
        }
    },
    onClick = onPick,
)
