package app.parchment.services.widgets

import android.content.Context
import app.parchment.lib.widgets.WidgetCache
import java.io.File
import kotlinx.serialization.json.Json

/** Which saved place each widget shows, and what was last fetched for them, in the app's private storage. */
class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "widget-cache.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun placeFor(widgetId: Int): String? = prefs.getString(key(widgetId), null)

    fun setPlace(widgetId: Int, placeId: String) = prefs.edit().putString(key(widgetId), placeId).apply()

    fun forget(widgetIds: IntArray) = prefs.edit().apply { widgetIds.forEach { remove(key(it)) } }.apply()

    @Synchronized
    fun cache(): WidgetCache = runCatching { json.decodeFromString(WidgetCache.serializer(), file.readText()) }.getOrDefault(WidgetCache())

    @Synchronized
    fun update(change: (WidgetCache) -> WidgetCache) = file.writeText(json.encodeToString(WidgetCache.serializer(), change(cache())))

    /** Sign-out: nothing fetched for the account stays. */
    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun key(widgetId: Int) = "place-$widgetId"
}
