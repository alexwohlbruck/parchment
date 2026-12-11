package app.parchment.lib.mapglobe

import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.GlobeSkyControls

/** The web's `GlobeSky` options (`globe-sky.ts`), as `maplibre-strategy.ts` hands them over. [timeMillis] null follows the clock. */
data class GlobeSkySettings(
    val satellite: Boolean,
    val hidden: Boolean,
    val lighting: Boolean,
    val timeMillis: Long?,
)

/** The six images in the engine's order (`GlobeSkyOptions.IMAGE_NIGHT_LIGHTS` … `IMAGE_MOON`), as the export script bundles them. */
val GLOBE_SKY_IMAGES = listOf("night-lights.webp", "milky-way.webp", "transmittance.png", "clouds.webp", "ocean-mask.webp", "moon.webp")
    .map { "globe-sky/globe-sky-$it" }

/**
 * Satellite and hybrid darken the night; an engraved standard map leaves space to the page; Day & night lights the
 * dark side; a fixed map time places the sun, a live one follows the clock.
 */
fun globeSkySettings(basemap: Basemap, mapStyle: String, dayNight: Boolean, fixedTimeMillis: Long?, controls: GlobeSkyControls) =
    GlobeSkySettings(
        satellite = basemap != Basemap.Standard,
        hidden = basemap == Basemap.Standard && mapStyle in controls.hiddenStyles,
        lighting = dayNight,
        timeMillis = fixedTimeMillis,
    )
