package app.parchment.wear.stores.outdoors

import app.parchment.lib.outdoors.MarkedLocation
import app.parchment.lib.outdoors.addingMarked
import app.parchment.lib.watch.WatchCommand
import app.parchment.services.storage.SecureStore
import app.parchment.wear.services.link.PhoneChannel
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Locations marked on the watch map (31n): up to 50, sealed on the watch and handed to the phone, which seals them into
 * the private *Marked locations* collection.
 */
class MarkedLocationsStore(private val secure: SecureStore?, private val phone: PhoneChannel) {
    @Serializable
    private data class Stored(val locations: List<MarkedLocation> = emptyList(), val unsent: List<String> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }
    private var stored = secure?.read(KEY)?.let { runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull() } ?: Stored()
    private val _locations = MutableStateFlow(stored.locations)
    val locations: StateFlow<List<MarkedLocation>> = _locations.asStateFlow()
    private val flushing = Mutex()

    fun location(id: String): MarkedLocation? = _locations.value.firstOrNull { it.id == id }

    fun mark(lat: Double, lng: Double, elevation: Double?, nowMs: Long = System.currentTimeMillis()): MarkedLocation {
        val marked = MarkedLocation(UUID.randomUUID().toString(), lat, lng, elevation, nowMs)
        val list = addingMarked(marked, stored.locations)
        save(Stored(list, (stored.unsent + marked.id).filter { id -> list.any { it.id == id } }))
        return marked
    }

    /** Off this watch; one already in the phone's collection stays there. */
    fun delete(id: String) = save(Stored(stored.locations.filter { it.id != id }, stored.unsent - id))

    /** Hands the phone what it hasn't had, oldest first, stopping at the first it doesn't take. */
    suspend fun flush() = flushing.withLock {
        while (true) {
            val id = stored.unsent.firstOrNull() ?: return@withLock
            location(id)?.let { if (phone.send(WatchCommand.AddMarkedLocation(it))?.ok != true) return@withLock }
            save(stored.copy(unsent = stored.unsent.drop(1)))
        }
    }

    fun clear() {
        stored = Stored()
        _locations.value = emptyList()
        secure?.remove(KEY)
    }

    private fun save(next: Stored) {
        stored = next
        _locations.value = next.locations
        secure?.write(KEY, json.encodeToString(Stored.serializer(), next))
    }

    private companion object {
        const val KEY = "marked-locations"
    }
}
