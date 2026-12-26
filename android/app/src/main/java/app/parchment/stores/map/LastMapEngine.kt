package app.parchment.stores.map

import android.content.Context
import androidx.core.content.edit
import app.parchment.lib.map.MapEngineId

/** The engine the last start drew with, readable before the settings load, so only that one is made ready. */
class LastMapEngine(context: Context) {
    private val prefs = context.getSharedPreferences("last-map-engine", Context.MODE_PRIVATE)

    val engine: MapEngineId = MapEngineId.from(prefs.getString(KEY, null))

    fun save(engine: MapEngineId) {
        if (prefs.getString(KEY, null) != engine.id) prefs.edit { putString(KEY, engine.id) }
    }

    private companion object {
        const val KEY = "engine"
    }
}
