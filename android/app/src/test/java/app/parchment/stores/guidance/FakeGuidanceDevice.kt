package app.parchment.stores.guidance

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.parchment.lib.guidance.CompassReading
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.i18n.Translate
import app.parchment.services.guidance.TransitGuidanceService
import app.parchment.services.speech.SpeechOptions
import app.parchment.stores.PreferenceStorage
import app.parchment.stores.preferences.NavigationPreferencesStore
import app.parchment.types.Coordinates
import app.parchment.types.StreetsPackage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

internal const val TEST_BASE_MS = 1_800_000_000_000L

internal class FakeGuidanceDevice : GuidanceDevice {
    var onFix: ((Fix) -> Unit)? = null
    var onAvailability: ((Boolean) -> Unit)? = null
    val spoken = mutableListOf<String>()
    var background = false
    var snapshot: GuidanceSnapshot? = null
    /** What `POST /directions/reroute` answers for a destination and mode. */
    var lastKnown: Fix? = null
    override val isForeground = true
    override val metric = true
    override val locale = "en-US"
    override fun startLocation(intervalMs: Long, onFix: (Fix) -> Unit, onAvailability: (Boolean) -> Unit) {
        this.onFix = onFix
        this.onAvailability = onAvailability
    }
    override fun stopLocation() {
        onFix = null
    }
    override fun startMotion(background: Boolean, driving: Boolean, onSample: (MotionSample) -> Unit) = Unit
    override fun stopMotion() = Unit
    override fun speak(text: String, options: SpeechOptions) {
        spoken += text
    }
    override fun stopSpeech() = Unit
    override fun releaseSpeech() = Unit
    override fun haptic() = Unit
    override fun startBackground(): Boolean = true.also { background = true }
    override fun stopBackground() {
        background = false
    }
    override val gpsOffWithScreen = false
    var compassReading = CompassReading(null, null, null)
    override fun compass() = compassReading
    /** Answers reroutes from one point to another by mode; none by default. */
    var reroutes: (from: Coordinates, to: Coordinates, mode: String) -> JsonObject? = { _, _, _ -> null }
    override suspend fun reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String, preferences: JsonObject?): JsonObject? =
        reroutes(position, destination, mode)
    /** What `POST /offline/corridor` answers; none by default. */
    var corridorPackage: StreetsPackage? = null
    val corridorRequests = mutableListOf<List<Coordinates>>()
    override suspend fun corridor(geometry: List<Coordinates>): StreetsPackage? = corridorPackage.also { corridorRequests += geometry }
    override fun lastKnownFix(): Fix? = lastKnown
    override fun saveSnapshot(snapshot: GuidanceSnapshot?) {
        this.snapshot = snapshot
    }
}

/** A store on the test clock, starting at [TEST_BASE_MS], whose keys are spoken as they are. */
internal fun TestScope.guidanceStore(device: FakeGuidanceDevice, transit: TransitGuidanceService? = null, premium: () -> Boolean = { false }, rememberFreeMode: (app.parchment.lib.guidance.FreeMode) -> Unit = {}): GuidanceStore {
    val storageScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val file = File.createTempFile("guidance", ".preferences_pb").apply { delete() }
    val storage = PreferenceStorage(PreferenceDataStoreFactory.create(scope = storageScope) { file }, storageScope)
    return GuidanceStore(backgroundScope, device, NavigationPreferencesStore(storage), Translate { key, _, _ -> key }, transit, premium, now = { TEST_BASE_MS + testScheduler.currentTime }, rememberFreeMode = rememberFreeMode, corridorWorker = StandardTestDispatcher(testScheduler))
}
