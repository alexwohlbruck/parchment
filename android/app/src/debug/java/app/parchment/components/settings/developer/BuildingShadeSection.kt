package app.parchment.components.settings.developer

import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.switchRow
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.map.ShadeOverrides
import app.parchment.lib.map.lighting.SkyPosition
import app.parchment.stores.developer.ShadeTunerStore
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt

private class Lever(val key: String, val label: String, val range: ClosedFloatingPointRange<Float>, val format: (Double) -> String = { it.roundToInt().toString() })

private val percent = { v: Double -> "${(v * 100).roundToInt()}%" }
private val number = { v: Double -> String.format(Locale.US, "%.2f", v) }
private val degrees = { v: Double -> "${v.roundToInt()}°" }

/** `SHADE_GROUPS`: the levers by what they shade. The sun's bearing and height show only while it's held by hand. */
private val groups = listOf(
    "Walls" to listOf(
        Lever("strength", "Contact strength", 0f..1f, percent),
        Lever("band", "Contact height", 0.05f..1f, percent),
        Lever("edge", "Roofline edge", 0f..1f, percent),
        Lever("edgeWidth", "Edge width", 0f..8f) { String.format(Locale.US, "%.2f dp", it) },
    ),
    "Cast shadow" to listOf(
        Lever("shadowAlpha", "Darkness at noon", 0f..1f, percent),
        Lever("fadeZoom", "Fade-in zooms", 0.1f..4f, number),
        Lever("topDownOpacity", "Top-down opacity", 0f..1f, percent),
    ),
    "Ground occlusion" to listOf(
        Lever("aoIntensity", "Intensity", 0f..2f, number),
        Lever("aoRadiusMin", "Radius min", 0f..200f),
        Lever("aoRadiusMax", "Radius max", 0f..400f),
    ),
)

private val sunLevers = listOf(
    Lever(ShadeTunerStore.SUN_AZIMUTH, "Bearing", 0f..359f, degrees),
    Lever(ShadeTunerStore.SUN_ALTITUDE, "Height", -5f..90f, degrees),
)

/** `BuildingShadeSection.vue`: the 3D buildings' shadows, occlusion and edges, applied to the map live and not saved. */
@Composable
fun BuildingShadeSection() {
    val t = rememberTranslate()
    val tuner = LocalAppContainer.current.shadeTuner
    val overrides by tuner.overrides.collectAsStateWithLifecycle()
    val base by tuner.base.collectAsStateWithLifecycle()
    fun update(change: (ShadeOverrides) -> ShadeOverrides) {
        tuner.overrides.value = change(tuner.overrides.value)
    }
    val held = overrides.sun
    fun sunValue(key: String) = when {
        held == null -> base[key] ?: 0.0
        key == ShadeTunerStore.SUN_AZIMUTH -> held.azimuth * 180 / PI
        else -> held.altitude * 180 / PI
    }
    fun value(key: String) = when (key) {
        ShadeTunerStore.SUN_AZIMUTH, ShadeTunerStore.SUN_ALTITUDE -> sunValue(key)
        else -> overrides.levers[key] ?: base[key] ?: 0.0
    }
    fun slider(lever: Lever, group: String, set: (Double) -> Unit) = SettingsRow(
        lever.label, group,
        trailing = { Text(lever.format(value(lever.key))) },
        below = { Slider(value = value(lever.key).toFloat(), onValueChange = { set(it.toDouble()) }, valueRange = lever.range) },
    )
    fun hold(key: String, degrees: Double) = update {
        val sun = SkyPosition(sunValue(ShadeTunerStore.SUN_AZIMUTH) * PI / 180, sunValue(ShadeTunerStore.SUN_ALTITUDE) * PI / 180)
        it.copy(sun = if (key == ShadeTunerStore.SUN_AZIMUTH) sun.copy(azimuth = degrees * PI / 180) else sun.copy(altitude = degrees * PI / 180))
    }
    val icon = @Composable { SettingsIcon(painterResource(R.drawable.maki_building)) }

    SettingsSection(
        title = t("settings.developer.buildingShading.title"),
        footer = t("settings.developer.buildingShading.description"),
        rows = buildList {
            add(switchRow("Enabled", icon, overrides.enabled, "Turn the whole effect off to compare against plain extrusions.") { on -> update { it.copy(enabled = on) } })
            add(slider(Lever(ShadeTunerStore.INTENSITY, "Sun hardness", 0f..0.9f, percent), "Sun") { v -> update { it.copy(lightIntensity = v) } })
            add(switchRow("Follow the real sun", icon, held == null) { follow ->
                if (follow) update { it.copy(sun = null) } else hold(ShadeTunerStore.SUN_AZIMUTH, sunValue(ShadeTunerStore.SUN_AZIMUTH))
            })
            if (held != null) sunLevers.forEach { lever -> add(slider(lever, "Sun") { v -> hold(lever.key, v) }) }
            add(switchRow("Ground effects", icon, overrides.groundEffects) { on -> update { it.copy(groundEffects = on) } })
            groups.forEach { (group, levers) ->
                levers.forEach { lever -> add(slider(lever, group) { v -> update { it.copy(levers = it.levers + (lever.key to v)) } }) }
            }
            add(SettingsRow("Reset", leading = { SettingsIcon(painterResource(R.drawable.ic_undo)) }, onClick = { tuner.overrides.value = ShadeOverrides() }))
        },
    )
}
