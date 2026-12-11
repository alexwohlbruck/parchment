package app.parchment.services.storage

import app.parchment.lib.storage.normalizeServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A cached document; a [stale] one still paints, and its caller refetches. */
data class CachedDocument(val row: String, val stale: Boolean)

/**
 * The web's `useAppDataCache`: public per-server documents in the device database. An entry is stale
 * when its schema version or the app's version changed, or it's older than the caller's maximum age.
 */
class ServerDocumentCache(
    private val dao: () -> ServerDocumentsDao,
    private val appVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun get(server: String, key: String, schemaVersion: Int = 1, maxAgeMs: Long? = DAY_MS): CachedDocument? =
        withContext(Dispatchers.IO) {
            val entry = dao().get(normalizeServer(server), key) ?: return@withContext null
            val stale = entry.schemaVersion != schemaVersion || entry.appVersion != appVersion ||
                (maxAgeMs != null && clock() - entry.fetchedAt > maxAgeMs)
            CachedDocument(entry.row, stale)
        }

    suspend fun put(server: String, key: String, row: String, schemaVersion: Int = 1) = withContext(Dispatchers.IO) {
        dao().put(ServerDocumentEntry(normalizeServer(server), key, row, clock(), schemaVersion, appVersion))
    }

    companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
