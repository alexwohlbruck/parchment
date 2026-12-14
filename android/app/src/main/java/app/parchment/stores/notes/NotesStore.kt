package app.parchment.stores.notes

import app.parchment.lib.notes.NoteTiles
import app.parchment.lib.notes.NotesCache
import app.parchment.types.OsmNote
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** `notes.store.ts`: the notes seen so far and when each tile was fetched, kept a day on disk as the web's `notes-cache` is. */
class NotesStore(
    private val file: File,
    private val now: () -> Long = System::currentTimeMillis,
    /** Notes a blocked mapper opened, or the user reported, stay off the map. */
    private val isHidden: (OsmNote) -> Boolean = { false },
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _cache = MutableStateFlow(
        runCatching { json.decodeFromString(NotesCache.serializer(), file.readText()) }.getOrNull()?.takeUnless { it.isExpired(now()) } ?: NotesCache(),
    )
    val cache: StateFlow<NotesCache> = _cache.asStateFlow()

    fun note(id: Long): OsmNote? = _cache.value.notes[id]

    fun unloadedTiles(bbox: NoteTiles.Bbox): List<String> = _cache.value.unloadedTiles(bbox, now())

    fun notesIn(bbox: NoteTiles.Bbox): List<OsmNote> = _cache.value.notesIn(bbox).filterNot(isHidden)

    fun loaded(tiles: List<String>, notes: List<OsmNote>) {
        _cache.value = _cache.value.markLoaded(tiles, now())
        merge(notes)
    }

    fun merge(notes: List<OsmNote>) {
        _cache.value = _cache.value.merge(notes, now())
        runCatching { file.writeText(json.encodeToString(NotesCache.serializer(), _cache.value)) }
    }

    fun clear() {
        _cache.value = NotesCache()
        file.delete()
    }
}
