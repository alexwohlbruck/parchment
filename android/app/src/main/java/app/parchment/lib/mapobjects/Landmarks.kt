package app.parchment.lib.mapobjects

import app.parchment.lib.mapstyle.LandmarkControls
import kotlin.math.floor

/**
 * The engine's landmark settings, as `maplibre-strategy.ts`'s `applyLandmarks` and `landmarkFlavor` set them.
 * [surfaces] are the 18 surface floats, null where the export has none for the style (the engine's flavor defaults).
 */
data class LandmarkSettings(
    val sourceId: String,
    val sourceLayer: String,
    val dark: Boolean,
    val reducedMotion: Boolean,
    val surfaces: FloatArray?,
    val opacity: Float = 1f,
    val indoorBuildings: List<String> = emptyList(),
) {
    override fun equals(other: Any?) = other is LandmarkSettings && sourceId == other.sourceId &&
        sourceLayer == other.sourceLayer && dark == other.dark && reducedMotion == other.reducedMotion &&
        opacity == other.opacity && indoorBuildings == other.indoorBuildings &&
        (surfaces?.contentEquals(other.surfaces) ?: (other.surfaces == null))

    override fun hashCode() = (sourceId.hashCode() * 31 + dark.hashCode()) * 31 + (surfaces?.contentHashCode() ?: 0)
}

/** The surfaces for a map style and flavor at the plants' [year] (0-1), interpolated between the export's samples. */
fun landmarkSurfaces(controls: LandmarkControls, mapStyle: String, flavor: String, seasons: Boolean, year: Double): FloatArray? {
    val table = controls.surfaces[mapStyle]?.get(flavor) ?: return null
    if (!seasons || table.seasonal.isEmpty()) return table.held.toFloatArray()
    val count = table.seasonal.size
    val at = (((year % 1) + 1) % 1) * count
    val i = floor(at).toInt() % count
    val t = (at - floor(at)).toFloat()
    val a = table.seasonal[i]
    val b = table.seasonal[(i + 1) % count]
    return FloatArray(a.size) { a[it] + (b[it] - a[it]) * t }
}

/**
 * Landmarks ride on the 3D objects setting, on the drawn map, while the style has their source; null turns them off.
 * [objects] carries the theme and the plants' year the objects use.
 */
fun landmarkSettings(
    controls: LandmarkControls?,
    hasSource: (String) -> Boolean,
    objects: ObjectSettings?,
    mapStyle: String,
    reducedMotion: Boolean,
): LandmarkSettings? {
    if (controls == null || objects == null || !hasSource(controls.sourceId)) return null
    val flavor = if (objects.dark) "dark" else "light"
    return LandmarkSettings(
        sourceId = controls.sourceId,
        sourceLayer = controls.sourceLayer,
        dark = objects.dark,
        reducedMotion = reducedMotion,
        surfaces = landmarkSurfaces(controls, mapStyle, flavor, objects.seasons, objects.year),
        opacity = objects.opacity,
    )
}
