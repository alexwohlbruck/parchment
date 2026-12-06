package app.parchment.services.place

import app.parchment.types.Place

// The web's services/place/place-cache.ts.

class CachedPlace(val data: Place, val fetchedAt: Long)

/** Place responses by request key, also indexed by place id, LRU over 50, stale after 10 minutes. */
class PlaceCache(private val clock: () -> Long = System::currentTimeMillis) {
    private val byRequestKey = LinkedHashMap<String, CachedPlace>()
    private val byPlaceId = HashMap<String, CachedPlace>()

    @Synchronized
    fun get(requestKey: String, placeId: String? = null): CachedPlace? =
        byRequestKey[requestKey] ?: placeId?.let(byPlaceId::get)

    @Synchronized
    fun set(requestKey: String, place: Place) {
        val record = CachedPlace(place, clock())
        byRequestKey.remove(requestKey)
        byRequestKey[requestKey] = record
        byPlaceId[place.id] = record
        while (byRequestKey.size > MAX_SIZE) {
            val oldest = byRequestKey.keys.first()
            val evicted = byRequestKey.remove(oldest)
            if (evicted != null && byPlaceId[evicted.data.id] === evicted) byPlaceId.remove(evicted.data.id)
        }
    }

    fun isStale(entry: CachedPlace) = clock() - entry.fetchedAt > STALE_TTL_MS

    @Synchronized
    fun clear() {
        byRequestKey.clear()
        byPlaceId.clear()
    }

    companion object {
        const val MAX_SIZE = 50
        const val STALE_TTL_MS = 10 * 60 * 1000L
    }
}

/** A stable key from query parameters, in sorted order. */
fun buildPlaceCacheKey(params: Map<String, String>) =
    params.keys.sorted().joinToString("&") { "$it=${params[it]}" }
