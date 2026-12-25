package app.parchment.components.map.look

import app.parchment.lib.map.BuildingShading
import org.maplibre.android.maps.FacadeOptions
import org.maplibre.android.maps.ShadingOptions

private fun List<Double>.floats() = FloatArray(size) { this[it].toFloat() }

internal fun BuildingShading.toEngine() = ShadingOptions().also { o ->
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

