package app.parchment.services.platform

import android.content.Context
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.platformSnapshot
import app.parchment.types.Bookmark
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * The Library as widgets, shortcuts and the tile see it (23d, 23e): written to the app's private storage whenever the
 * bookmarks change (debounced), read back at launch so a widget updating in a cold process has it. Signing out empties
 * it at once.
 */
class PlatformSnapshotStore(
    context: Context,
    private val scope: CoroutineScope,
    private val label: (String) -> String,
) {
    private val file = File(context.filesDir, "platform-snapshot.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val _snapshot = MutableStateFlow(read())
    val snapshot: StateFlow<PlatformSnapshot> = _snapshot

    /** Called after each change that reaches the file: reload widgets, rebuild shortcuts, refresh the tile. */
    var onChange: (PlatformSnapshot) -> Unit = {}

    @OptIn(FlowPreview::class)
    fun start(signedIn: StateFlow<Boolean>, loaded: StateFlow<Boolean>, bookmarks: StateFlow<List<Bookmark>>) {
        scope.launch {
            var wasSignedIn = signedIn.value
            signedIn.drop(1).collect { now ->
                if (wasSignedIn && !now) publish(PlatformSnapshot())
                wasSignedIn = now
            }
        }
        scope.launch {
            combine(signedIn, loaded, bookmarks) { inside, ready, places -> Triple(inside, ready, places) }
                .filter { (inside, ready) -> inside && ready }
                .debounce(DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { (_, _, places) -> publish(platformSnapshot(true, places, label)) }
        }
    }

    /** A debug launch's snapshot, kept in memory only. */
    fun useFixture(next: PlatformSnapshot) {
        _snapshot.value = next
        onChange(next)
    }

    private suspend fun publish(next: PlatformSnapshot) {
        if (next == _snapshot.value) return
        _snapshot.value = next
        withContext(Dispatchers.IO) {
            if (next.signedIn) file.writeText(json.encodeToString(PlatformSnapshot.serializer(), next)) else file.delete()
        }
        onChange(next)
    }

    private fun read(): PlatformSnapshot =
        runCatching { json.decodeFromString(PlatformSnapshot.serializer(), file.readText()) }.getOrDefault(PlatformSnapshot())

    companion object {
        private const val DEBOUNCE_MS = 2_000L
    }
}
