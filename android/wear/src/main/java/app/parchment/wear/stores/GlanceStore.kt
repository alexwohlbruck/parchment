package app.parchment.wear.stores

import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.NearbyCache
import app.parchment.services.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A travel time the watch fetched: seconds in [mode], when. */
@Serializable
data class GlanceTime(val seconds: Double, val mode: String, val atMs: Long)

/** What the complications and tiles show (31g), filled by the app and by [app.parchment.wear.services.glance.GlanceWorker]. */
@Serializable
data class GlanceData(
    val nearby: NearbyCache? = null,
    val leaveBy: LeaveByCache? = null,
    /** Travel times by place id, for *Directions home* and the Places tile. */
    val times: Map<String, GlanceTime> = emptyMap(),
)

/** [GlanceData], sealed on disk like the context, since it names the user's places. */
class GlanceStore(private val secure: SecureStore?) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _data = MutableStateFlow(secure?.read(KEY)?.let { runCatching { json.decodeFromString(GlanceData.serializer(), it) }.getOrNull() } ?: GlanceData())
    val data: StateFlow<GlanceData> = _data.asStateFlow()

    fun update(change: (GlanceData) -> GlanceData) {
        _data.update(change)
        secure?.write(KEY, json.encodeToString(GlanceData.serializer(), _data.value))
    }

    fun clear() {
        _data.value = GlanceData()
        secure?.remove(KEY)
    }

    private companion object {
        const val KEY = "glance"
    }
}
