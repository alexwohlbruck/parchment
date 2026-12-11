package app.parchment.stores.library

import android.util.Log
import app.parchment.services.library.CollectionsService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.Collection
import app.parchment.types.DecryptedPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The web's private-points.store.ts: decrypted places of private collections, by collection id, in memory
 * only. Loaded lazily, when a collection's page opens or its map row is on; concurrent loads share one fetch.
 */
class PrivatePointsStore(private val service: CollectionsService) : AccountScoped {
    private var session: AccountSession? = null
    private val inFlight = mutableMapOf<String, CompletableDeferred<List<DecryptedPoint>>>()

    private val _points = MutableStateFlow<Map<String, List<DecryptedPoint>>>(emptyMap())
    val points: StateFlow<Map<String, List<DecryptedPoint>>> = _points.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        inFlight.clear()
        _points.value = emptyMap()
    }

    fun isLoaded(collectionId: String) = collectionId in _points.value

    suspend fun load(collection: Collection): List<DecryptedPoint> {
        _points.value[collection.id]?.let { return it }
        inFlight[collection.id]?.let { return it.await() }
        val session = session ?: return emptyList()
        val pending = CompletableDeferred<List<DecryptedPoint>>().also { inFlight[collection.id] = it }
        val loaded = try {
            service.points(session.server, session.account.userId, collection).also {
                if (session === this.session) _points.update { map -> map + (collection.id to it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't load the points of ${collection.id}", e)
            emptyList()
        } finally {
            inFlight.remove(collection.id)
        }
        pending.complete(loaded)
        return loaded
    }

    fun add(point: DecryptedPoint) = _points.update { map -> map + (point.collectionId to (map[point.collectionId].orEmpty() + point)) }

    fun remove(collectionId: String, pointId: String) =
        _points.update { map -> map[collectionId]?.let { map + (collectionId to it.filterNot { p -> p.id == pointId }) } ?: map }

    fun clearAll() {
        _points.value = emptyMap()
    }

    /** Drops a collection's plaintext, so the next [load] decrypts again. */
    fun clear(collectionId: String) = _points.update { it - collectionId }

    private companion object {
        const val TAG = "PrivatePointsStore"
    }
}
