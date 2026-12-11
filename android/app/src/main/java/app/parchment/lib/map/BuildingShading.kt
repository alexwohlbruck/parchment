package app.parchment.lib.map

import app.parchment.lib.map.lighting.CastShadow
import app.parchment.lib.map.lighting.ShadeLight
import app.parchment.lib.map.lighting.shadeLight
import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.ShadingTuning
import app.parchment.lib.mapstyle.ShadowModeShading

// The web's `applyBuildingShade`, `updateSunShadow` and `setShadowMode` (maplibre-strategy.ts), as plain values.

/** The engine's `shadowAlpha` when the style leaves it unset. */
private const val ENGINE_SHADOW_ALPHA = 0.35

/** The stored shadow mode: the web's `shadows` map setting. */
enum class ShadowMode(val id: String) {
    Off("off"), Tilted("tilted"), Always("always");

    companion object {
        val DEFAULT = Always

        fun from(id: String?) = entries.find { it.id == id } ?: DEFAULT
    }
}

/**
 * What the engine shades with: the flavor's [tuning] under the map style's tints, with the sun's direction, length
 * and darkness, and `edgeWidth` in device pixels; [visibility] and [pitchRamp] from the shadow mode; and the style
 * [light] that agrees with the sun.
 */
data class BuildingShading(
    val tuning: ShadingTuning,
    val minZoom: Double?,
    val heightScale: Double,
    val visibility: Double,
    val pitchRamp: Pair<Double, Double>?,
    val opacity: Double,
    val light: ShadeLight,
)

/** The shading for 3D buildings in [flavor] and [mapStyle] under [shadow]; null when the style has none for the flavor. */
fun buildingShading(
    controls: MapControls,
    flavor: String,
    mapStyle: String,
    mode: ShadowMode,
    shadow: CastShadow,
    minZoom: Double?,
    screenScale: Double,
    opacity: Double,
): BuildingShading? {
    val shading = controls.shading[flavor] ?: return null
    val base = shading.options.overlaid(shading.themes[mapStyle] ?: ShadingTuning())
    val visibility = controls.shadowModes[mode.id] ?: ShadowModeShading()
    return BuildingShading(
        tuning = base.copy(
            edgeWidth = base.edgeWidth?.let { it * screenScale },
            shadowOffset = listOf(shadow.offset.first, shadow.offset.second),
            shadowAlpha = (base.shadowAlpha ?: ENGINE_SHADOW_ALPHA) * shadow.strength,
        ),
        minZoom = minZoom,
        heightScale = shadow.heightScale,
        visibility = visibility.visibility ?: 1.0,
        pitchRamp = visibility.visibilityPitchRamp?.takeIf { it.size == 2 }?.let { it[0] to it[1] },
        opacity = opacity,
        light = shadeLight(shadow.offset, shadow.altitude, shading.styleLightIntensity),
    )
}
