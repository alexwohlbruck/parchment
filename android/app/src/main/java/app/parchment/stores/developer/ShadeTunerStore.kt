package app.parchment.stores.developer

import app.parchment.lib.map.ShadeOverrides
import app.parchment.lib.map.levers
import app.parchment.lib.map.lighting.SkyPosition
import app.parchment.lib.mapstyle.ShadingTuning
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI

/**
 * The Developer page's building lighting levers, which the map applies live. Only debug builds write them; the map
 * reports its own values into [base] so untouched levers start there.
 */
class ShadeTunerStore {
    val overrides = MutableStateFlow(ShadeOverrides())
    val base = MutableStateFlow<Map<String, Double>>(emptyMap())

    fun record(tuning: ShadingTuning?, lightIntensity: Double?, sun: SkyPosition) {
        val values = (tuning?.levers() ?: emptyMap()) + listOfNotNull(
            lightIntensity?.let { INTENSITY to it },
            SUN_AZIMUTH to (sun.azimuth * 180 / PI + 360) % 360,
            SUN_ALTITUDE to sun.altitude * 180 / PI,
        )
        if (values != base.value) base.value = values
    }

    companion object {
        const val INTENSITY = "intensity"
        const val SUN_AZIMUTH = "sunAzimuth"
        const val SUN_ALTITUDE = "sunAltitude"
    }
}
