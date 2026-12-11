package app.parchment.lib.measure

import java.util.Locale

// The web's composables/map/useMeasureUnits.ts, as a value the panel holds.

/**
 * A panel's units: its own system (starting from the app's, never changing it), and per kind either the unit
 * that suits the magnitude or, once cycled, a fixed one. Distance and area cycle independently.
 */
data class MeasureUnits(
    val system: MeasureSystem,
    private val distanceIndex: Int? = null,
    private val areaIndex: Int? = null,
) {
    /** Switching the system goes back to automatic units. */
    fun withSystem(next: MeasureSystem) = MeasureUnits(next)

    /** Null for zero, so the readout can show a placeholder. */
    fun formatDistance(meters: Double, locale: Locale): String? = when {
        meters == 0.0 -> null
        distanceIndex == null -> formatMeasureDistance(meters, system, locale)
        else -> formatMeasureInUnit(meters, DISTANCE_UNITS.getValue(system)[distanceIndex], locale)
    }

    fun formatArea(squareMeters: Double, locale: Locale): String? = when {
        squareMeters == 0.0 -> null
        areaIndex == null -> formatMeasureArea(squareMeters, system, locale)
        else -> formatMeasureInUnit(squareMeters, AREA_UNITS.getValue(system)[areaIndex], locale)
    }

    /** The first cycle adopts the unit being shown, so the value doesn't jump before it steps. */
    fun cycleDistance(meters: Double): MeasureUnits {
        val units = DISTANCE_UNITS.getValue(system)
        val from = distanceIndex ?: smartDistanceUnitIndex(meters, system)
        return copy(distanceIndex = (from + 1) % units.size)
    }

    fun cycleArea(squareMeters: Double): MeasureUnits {
        val units = AREA_UNITS.getValue(system)
        val from = areaIndex ?: smartAreaUnitIndex(squareMeters, system)
        return copy(areaIndex = (from + 1) % units.size)
    }
}
