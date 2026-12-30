package app.parchment.services.watch

import android.content.SharedPreferences
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.outdoors.MarkedLocation
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchReply
import app.parchment.services.library.CollectionDraft
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import kotlinx.coroutines.CancellationException

/**
 * Saves the watch's marked locations (31n) into a private, end-to-end encrypted *Marked locations* collection, so
 * they sync to the user's devices and the server never sees where they are.
 */
class WatchMarkedLocations(
    private val collections: () -> List<Collection>,
    private val create: suspend (CollectionDraft) -> Collection,
    private val write: suspend (Collection, CollectionPoint) -> Unit,
    private val prefs: SharedPreferences,
    private val t: (String) -> String,
) {
    suspend fun save(marked: MarkedLocation): WatchReply = try {
        val collection = collection() ?: return WatchReply(false, WatchError.failed)
        write(collection, point(marked, t("watch.map.marked")))
        WatchReply(true)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        WatchReply(false, WatchError.failed)
    }

    /** The kept collection; a new one only when none was made, so a library not yet loaded never makes a second. */
    private suspend fun collection(): Collection? {
        val kept = prefs.getString(COLLECTION_ID, null)
        if (kept != null) return collections().firstOrNull { it.id == kept && it.isPrivate }
        return create(draft(t("watch.map.markedLocations"))).also { prefs.edit().putString(COLLECTION_ID, it.id).apply() }
    }

    companion object {
        private const val COLLECTION_ID = "marked-locations-collection"

        fun draft(name: String) = CollectionDraft(name, icon = "Flag", scheme = CollectionScheme.USER_E2EE)

        fun point(marked: MarkedLocation, name: String) = CollectionPoint(name = name, lat = marked.lat, lng = marked.lng, icon = "flag")
    }
}
