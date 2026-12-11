package app.parchment.services.widgets

import android.content.Context
import app.parchment.lib.widgets.WidgetCache
import java.io.File
import kotlinx.serialization.json.Json

/** What the widgets last fetched, and which candidate each kind shows, in the app's private storage. */
class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "widget-cache.json")
    /** Pictures widgets show: Want to go's photos, Around you's maps. */
    private val pictures = File(context.filesDir, "widgets")
    private val json = Json { ignoreUnknownKeys = true }

    /** Set by a design-pass launch, so the refresh job leaves the fixture's data alone. */
    @Volatile
    var fixture = false

    /** A picture's file, by name; its folder is made on demand. */
    fun picture(name: String) = File(pictures.apply { mkdirs() }, name)

    @Synchronized
    fun cache(): WidgetCache = runCatching { json.decodeFromString(WidgetCache.serializer(), file.readText()) }.getOrDefault(WidgetCache())

    @Synchronized
    fun update(change: (WidgetCache) -> WidgetCache) = file.writeText(json.encodeToString(WidgetCache.serializer(), change(cache())))

    /** Sign-out: nothing fetched for the account stays. */
    @Synchronized
    fun clear() {
        file.delete()
        pictures.deleteRecursively()
    }

    /** Which of a widget kind's candidates it shows; forgotten after an hour, so it goes back to its best guess. */
    fun offset(kind: String, nowMs: Long = System.currentTimeMillis()): Int =
        if (nowMs - prefs.getLong("cycle-at-$kind", 0) < CYCLE_FORGET_MS) prefs.getInt("cycle-$kind", 0) else 0

    fun advance(kind: String, nowMs: Long = System.currentTimeMillis()) =
        prefs.edit().putInt("cycle-$kind", offset(kind, nowMs) + 1).putLong("cycle-at-$kind", nowMs).apply()

    fun <T> pick(kind: String, items: List<T>): T? = if (items.isEmpty()) null else items[offset(kind) % items.size]

    private companion object {
        const val CYCLE_FORGET_MS = 3_600_000L
    }
}
