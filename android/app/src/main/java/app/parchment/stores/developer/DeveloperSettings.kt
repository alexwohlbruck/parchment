package app.parchment.stores.developer

import android.content.Context
import androidx.core.content.edit

/**
 * The Developer page's switches, kept on this device only and never synced. Only debug builds read them: release has
 * no Developer page, so nothing ever writes them there.
 */
class DeveloperSettings(context: Context) {
    private val prefs = context.getSharedPreferences("developer", Context.MODE_PRIVATE)

    var simulateNavigation: Boolean
        get() = prefs.getBoolean(SIMULATE, false)
        set(value) = prefs.edit { putBoolean(SIMULATE, value) }

    var rate: Int
        get() = prefs.getInt(RATE, 1).takeIf { it in RATES } ?: 1
        set(value) = prefs.edit { putInt(RATE, value) }

    /** The simulated drive's speed, or null with the switch off. */
    val speedMps: Double? get() = if (simulateNavigation) BASE_MPS * rate else null

    companion object {
        val RATES = listOf(1, 2, 4, 8, 16)

        /** 1× drives at 50 km/h. */
        const val BASE_MPS = 13.9
        private const val SIMULATE = "simulate"
        private const val RATE = "simulate-rate"
    }
}
