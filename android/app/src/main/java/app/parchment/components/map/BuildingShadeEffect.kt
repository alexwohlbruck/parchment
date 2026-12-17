package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import app.parchment.lib.map.BuildingShading
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.buildingShading
import app.parchment.lib.map.shadingTuning
import app.parchment.lib.map.lighting.sunPosition
import app.parchment.LocalAppContainer
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.map.lighting.castShadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.maplibre.android.maps.FacadeOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.ShadingOptions
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.light.Position

/** The sun moves a quarter of a degree a minute. */
private const val SUN_TICK_MS = 60_000L

/**
 * The 3D buildings' shading, as the web's `applyBuildingShade`: on with 3D buildings, set from the flavor's tuning
 * after every style load, and the sun (with the style light) recomputed when the camera comes to rest and every
 * minute. [now] is the clock, which a debug launch can fix.
 */
@Composable
internal fun BuildingShadeEffect(state: MapCanvasState, buildings3d: Boolean, shadows: ShadowMode, now: () -> Long) {
    val screenScale = LocalDensity.current.density.toDouble()
    val tuner = LocalAppContainer.current.shadeTuner
    val overrides by tuner.overrides.collectAsStateWithLifecycle()
    LaunchedEffect(state.loadedStyle, buildings3d, shadows, screenScale, overrides) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val map = state.map ?: return@LaunchedEffect
        val source = loaded.source
        val layer = source.controls.buildings3d?.layer?.let { loaded.style.getLayerAs<FillExtrusionLayer>(it) }
        if (!buildings3d || layer == null || source.controls.shading[source.flavor] == null) {
            map.setShading(null)
            return@LaunchedEffect
        }
        fun apply() {
            if (!loaded.style.isFullyLoaded) return
            val center = map.cameraPosition.target ?: return
            val sun = sunPosition(now(), center.latitude, center.longitude)
            val shading = buildingShading(
                source.controls, source.flavor, source.mapStyle, shadows,
                castShadow(now(), center.latitude, center.longitude, overrides.sun ?: sun),
                minZoom = layer.minZoom.toDouble(),
                screenScale = screenScale,
                opacity = (layer.fillExtrusionOpacity.value as? Number)?.toDouble() ?: 1.0,
                overrides = overrides,
            ) ?: return
            tuner.record(shadingTuning(source.controls, source.flavor, source.mapStyle), source.controls.shading[source.flavor]?.styleLightIntensity, sun)
            map.setShading(shading.toEngine())
            loaded.style.light?.apply {
                anchor = Property.ANCHOR_MAP
                val (radial, azimuthal, polar) = shading.light.position
                position = Position(radial.toFloat(), azimuthal.toFloat(), polar.toFloat())
                intensity = shading.light.intensity.toFloat()
            }
        }
        coroutineScope {
            launch {
                while (true) {
                    delay(SUN_TICK_MS)
                    apply()
                }
            }
            snapshotFlow { state.isMoving }.filter { !it }.collect { apply() }
        }
    }
}

private fun List<Double>.floats() = FloatArray(size) { this[it].toFloat() }

private fun BuildingShading.toEngine() = ShadingOptions().also { o ->
    val t = tuning
    if (!enabled) o.enabled = false
    if (!groundEffects) {
        o.sunShadows = false
        o.groundOcclusion = false
    }
    minZoom?.let { o.minZoom = it }
    o.heightScale = heightScale.toFloat()
    o.visibility = visibility.toFloat()
    pitchRamp?.let { (from, to) ->
        o.visibilityPitchFrom = from
        o.visibilityPitchTo = to
    }
    o.opacity = opacity.toFloat()
    t.shadowOffset?.let { o.shadowOffset = it.floats() }
    t.edgeWidth?.let { o.edgeWidth = it.toFloat() }
    t.band?.let { o.band = it.toFloat() }
    t.fadeZoom?.let { o.fadeZoom = it.toFloat() }
    t.topDownOpacity?.let { o.topDownOpacity = it.toFloat() }
    t.aoRadiusMin?.let { o.aoRadiusMin = it.toFloat() }
    t.aoRadiusMax?.let { o.aoRadiusMax = it.toFloat() }
    t.shadowAlpha?.let { o.shadowAlpha = it.toFloat() }
    t.aoIntensity?.let { o.aoIntensity = it.toFloat() }
    t.strength?.let { o.strength = it.toFloat() }
    t.edge?.let { o.edge = it.toFloat() }
    t.sunTint?.let { o.sunTint = it.floats() }
    t.skyTint?.let { o.skyTint = it.floats() }
    t.shadowColor?.let { o.shadowColor = it.floats() }
    t.wallRise?.let { o.wallRise = it.toFloat() }
    t.roofLift?.let { o.roofLift = it.toFloat() }
    t.lightIntensity?.let { o.lightIntensity = it.toFloat() }
    t.spillColor?.let { o.spillColor = it.floats() }
    t.lightBlur?.let { o.lightBlur = it.toFloat() }
    o.facades = t.facades?.let { f ->
        FacadeOptions().apply {
            glass = f.glass.floats()
            glassMix = f.glassMix.toFloat()
            night = f.night.toFloat()
            windowLight = f.windowLight.floats()
            windowGlow = f.windowGlow.toFloat()
            litScale = f.litScale.toFloat()
        }
    }
}

