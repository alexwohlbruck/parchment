package app.parchment.lib.mapobjects

import java.time.LocalDate
import kotlin.math.abs

/** High summer, where plants that don't follow the seasons stay. */
const val MIDSUMMER = 182.0 / 365

/** Latitudes nearer the equator than this stay in high summer all year. */
private const val EVERGREEN_LATITUDE = 27.0

/** The 3D objects' settings, as `maplibre-strategy.ts`'s `applyObjectLayer` and `plantYear` set them. [year] is 0-1 from January 1st in the north. */
data class ObjectSettings(val dark: Boolean, val seasons: Boolean, val year: Double, val opacity: Float)

/** Objects belong to the drawn map, not to aerial imagery (`objectsShown`): [standard] is false for Hybrid and Aerial. */
fun objectsShown(objects3d: Boolean, standard: Boolean) = objects3d && standard

/** Days since January 1st. */
fun dayOfYear(date: LocalDate) = date.dayOfYear - 1

/** Where the plants' year stands on a day, 0-1 from January 1st in the north, a half-year on in the south. */
fun yearAt(day: Int, lat: Double): Double {
    if (abs(lat) < EVERGREEN_LATITUDE) return MIDSUMMER
    return (day / 365.0 + if (lat < 0) 0.5 else 0.0) % 1
}

fun objectSettings(dark: Boolean, seasons: Boolean, date: LocalDate, latitude: Double, opacity: Float = 1f) = ObjectSettings(
    dark = dark,
    seasons = seasons,
    year = if (seasons) yearAt(dayOfYear(date), latitude) else MIDSUMMER,
    opacity = opacity,
)
