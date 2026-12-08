package app.parchment.stores.locationhistory

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import app.parchment.lib.api.ApiException
import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.lib.integrations.DawarichConfig
import app.parchment.lib.locationhistory.BackgroundOutcome
import app.parchment.lib.locationhistory.RecordingMode
import app.parchment.lib.locationhistory.RecordingUpload
import app.parchment.services.locationhistory.LocationRecorder
import app.parchment.services.locationhistory.RecordingBuffer
import app.parchment.services.locationhistory.RecordingResumeWorker
import app.parchment.services.locationhistory.RecordingSink
import app.parchment.services.locationhistory.RecordingUploadWorker
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.SettingEntry
import app.parchment.services.sync.MutationContext
import app.parchment.services.sync.MutationHandler
import app.parchment.services.sync.MutationQueue
import app.parchment.services.sync.MutationStatus
import app.parchment.stores.integrations.IntegrationsStore
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Account `settings` row `location-recording`; times in epoch milliseconds. */
@Serializable
data class RecordingSettings(
    val enabled: Boolean = false,
    val mode: String = RecordingMode.Routes.id,
    val pausedUntil: Long? = null,
    val pausedIndefinitely: Boolean = false,
    val lastSaved: Long? = null,
    val refused: Boolean = false,
) {
    fun isPaused(now: Instant) = pausedIndefinitely || (pausedUntil?.let { it > now.toEpochMilli() } ?: false)
}

/** The main switch's second line, first match wins. */
sealed interface RecordingStatus {
    data object Off : RecordingStatus
    data object NeedsTracker : RecordingStatus
    data object NeedsAlways : RecordingStatus
    data object NeedsPrecise : RecordingStatus
    data object TrackerRefused : RecordingStatus
    data object NeedsHttps : RecordingStatus
    data object SavingBattery : RecordingStatus
    data class Paused(val until: Instant?) : RecordingStatus
    data class Saved(val at: Instant) : RecordingStatus
    data object Recording : RecordingStatus

    val isProblem get() = this == NeedsAlways || this == NeedsPrecise || this == TrackerRefused || this == NeedsHttps
}

/**
 * 18d on this device: whether the phone records, how much, the points waiting to reach the user's Dawarich, and the one
 * line that says how it's going. Recording belongs to the account that turned it on.
 */
class LocationRecordingStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val accounts: AccountScope,
    private val integrations: IntegrationsStore,
    private val queue: MutationQueue,
    private val recorder: LocationRecorder,
    private val sink: RecordingSink,
    private val label: () -> String,
    private val fixture: () -> Boolean = { false },
) : AccountScoped {
    private val _settings = MutableStateFlow(RecordingSettings())
    val settings: StateFlow<RecordingSettings> = _settings.asStateFlow()

    private val _permission = MutableStateFlow<BackgroundOutcome?>(null)
    val permission: StateFlow<BackgroundOutcome?> = _permission.asStateFlow()

    private val _waiting = MutableStateFlow(0)
    val waiting: StateFlow<Int> = _waiting.asStateFlow()

    private val _savingBattery = MutableStateFlow(false)
    val savingBattery: StateFlow<Boolean> = _savingBattery.asStateFlow()

    private var account: AccountSession? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private val pending = mutableListOf<Pair<Instant, JsonObject>>()

    init {
        recorder.onPoints = ::buffer
        recorder.onStay = { scope.launch { batch() } }
        scope.launch { queue.entries.collect { refreshCounts() } }
    }

    val hasTracker get() = fixture() || integrations.isLocationHistoryActive

    fun status(now: Instant = Instant.now()): RecordingStatus {
        val settings = _settings.value
        val permission = _permission.value
        return when {
            !hasTracker -> RecordingStatus.NeedsTracker
            !settings.enabled -> RecordingStatus.Off
            permission == BackgroundOutcome.NeedsAlways || permission == BackgroundOutcome.Denied -> RecordingStatus.NeedsAlways
            permission == BackgroundOutcome.NeedsPrecise -> RecordingStatus.NeedsPrecise
            settings.refused -> RecordingStatus.TrackerRefused
            integrations.dawarichCredentials()?.url?.let { !DawarichConfig.isHttps(it) } == true -> RecordingStatus.NeedsHttps
            _savingBattery.value -> RecordingStatus.SavingBattery
            settings.isPaused(now) -> RecordingStatus.Paused(if (settings.pausedIndefinitely) null else settings.pausedUntil?.let(Instant::ofEpochMilli))
            else -> settings.lastSaved?.let { RecordingStatus.Saved(Instant.ofEpochMilli(it)) } ?: RecordingStatus.Recording
        }
    }

    val trackerUrl: String? get() = integrations.dawarichCredentials()?.url

    /** After the shared permission flow: on when it granted, else on with the refusal said inline. */
    fun turnOn(outcome: BackgroundOutcome) {
        if (outcome == BackgroundOutcome.Cancelled) return
        _permission.value = outcome.takeIf { it != BackgroundOutcome.Granted }
        update { it.copy(enabled = true) }
        apply()
    }

    /** Stops at once and unregisters everything; points already buffered still upload. */
    fun turnOff() {
        update { it.copy(enabled = false) }
        apply()
    }

    fun setMode(mode: RecordingMode) {
        update { it.copy(mode = mode.id) }
        apply()
    }

    /** Null pauses until resumed. */
    fun pause(until: Instant?) {
        update { it.copy(pausedUntil = until?.toEpochMilli(), pausedIndefinitely = until == null) }
        RecordingResumeWorker.schedule(context, until)
        apply()
    }

    fun pauseFromNotification() = pause(Instant.now().plusSeconds(PAUSE_HOUR_S))

    fun resume() {
        update { it.copy(pausedUntil = null, pausedIndefinitely = false) }
        RecordingResumeWorker.schedule(context, null)
        apply()
    }

    /** Clears a refusal too, so a fixed key drains the buffer. */
    suspend fun uploadNow() {
        update { it.copy(refused = false) }
        batch()
        queue.entries.value.filter { it.type == UPLOAD_TYPE && it.status == MutationStatus.Failed }.forEach { queue.retry(it.id) }
        queue.flush()
    }

    suspend fun deleteWaiting() {
        val account = account ?: return
        RecordingBuffer(account.database, account.vault).clear()
        queue.entries.value.filter { it.type == UPLOAD_TYPE && it.status != MutationStatus.Syncing }.forEach { queue.dismiss(it.id) }
        refreshCounts()
    }

    /** Re-reads permission, battery and pause: on every foreground, at boot, after an update and when a timed pause ends. */
    fun reapply() {
        if (_settings.value.enabled) _permission.value = recorder.missingPermission()
        apply()
        scope.launch { batch() }
    }

    suspend fun flushInBackground() {
        withTimeoutOrNull(ACCOUNT_WAIT_MS) { accounts.current.first { it != null } } ?: return
        batch()
        queue.flush()
    }

    override suspend fun open(account: AccountSession) {
        this.account = account
        account.settings.get(SETTINGS_KEY)?.let { text ->
            runCatching { json.decodeFromString(RecordingSettings.serializer(), text) }.getOrNull()?.let { _settings.value = it }
        }
        if (pending.isNotEmpty()) {
            val points = pending.toList()
            pending.clear()
            buffer(points)
        }
        watchBattery()
        refreshCounts()
        reapply()
    }

    /** Signing out stops recording; the account's database, and its buffer with it, goes with the account. */
    override fun close() {
        recorder.apply(null)
        batteryReceiver?.let { context.unregisterReceiver(it) }
        batteryReceiver = null
        account = null
        pending.clear()
        _settings.value = RecordingSettings()
        _waiting.value = 0
        _permission.value = null
    }

    private fun apply() {
        val settings = _settings.value
        if (settings.pausedUntil?.let { it <= System.currentTimeMillis() } == true) update { it.copy(pausedUntil = null) }
        val running = settings.enabled && hasTracker && _permission.value == null && account != null
        recorder.apply(
            if (running) LocationRecorder.Config(RecordingMode.of(settings.mode), _savingBattery.value, _settings.value.isPaused(Instant.now())) else null,
        )
    }

    private fun buffer(points: List<Pair<Instant, JsonObject>>) {
        val account = account ?: return run { pending += points }
        scope.launch {
            val buffer = RecordingBuffer(account.database, account.vault)
            buffer.append(points)
            if (RecordingUpload.isDue(buffer.count(), buffer.oldest(), Instant.now())) batch() else refreshCounts()
        }
    }

    /** Up to 500 of the oldest points into the queue, oldest first, while the tracker isn't refusing. */
    suspend fun batch() {
        val account = account ?: return
        if (_settings.value.refused) return
        val buffer = RecordingBuffer(account.database, account.vault)
        while (true) {
            val batch = buffer.oldestBatch() ?: break
            if (batch.features.isNotEmpty()) enqueue(batch.features)
            buffer.drop(batch.through)
        }
        refreshCounts()
        RecordingUploadWorker.schedule(context)
    }

    private suspend fun enqueue(points: List<JsonObject>) {
        val payload = buildJsonObject {
            put("batchId", UUID.randomUUID().toString())
            put("points", JsonArray(points))
        }
        queue.enqueue(UPLOAD_TYPE, payload, label())
    }

    private fun refreshCounts() {
        val account = account ?: return
        scope.launch {
            val buffered = RecordingBuffer(account.database, account.vault).count()
            val queued = queue.entries.value.filter { it.type == UPLOAD_TYPE }.sumOf { points(it.payload).size }
            _waiting.value = buffered + queued
        }
    }

    /** `location-history.upload`: one batch straight to the user's Dawarich, with the credentials opened for this call only. */
    val uploadHandler = object : MutationHandler {
        override suspend fun execute(payload: JsonElement, ctx: MutationContext) {
            val credentials = integrations.dawarichCredentials()?.takeIf { DawarichConfig.isHttps(it.url) }
                ?: throw NetworkException(NetworkErrorKind.Unreachable)
            val points = points(payload)
            val status = sink.post(points, credentials) ?: throw NetworkException(NetworkErrorKind.Unreachable)
            when (RecordingUpload.outcome(status)) {
                RecordingUpload.Outcome.Saved -> {
                    integrations.clearDegraded(DawarichConfig.INTEGRATION_ID)
                    update { it.copy(lastSaved = System.currentTimeMillis(), refused = false) }
                }
                RecordingUpload.Outcome.Retry -> throw NetworkException(NetworkErrorKind.Unreachable)
                RecordingUpload.Outcome.Refused -> {
                    integrations.markDegraded(DawarichConfig.INTEGRATION_ID)
                    update { it.copy(refused = true) }
                    throw ApiException(status)
                }
                RecordingUpload.Outcome.Split -> RecordingUpload.halves(points).forEach { enqueue(it) }
                RecordingUpload.Outcome.Failed -> throw ApiException(status)
            }
        }
    }

    private fun update(change: (RecordingSettings) -> RecordingSettings) {
        val next = change(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        val account = account ?: return
        val text = json.encodeToString(RecordingSettings.serializer(), next)
        account.persist(SETTINGS_KEY) { account.settings.put(SettingEntry(SETTINGS_KEY, text)) }
    }

    private fun watchBattery() {
        if (batteryReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refreshBattery(intent.takeIf { it.action == Intent.ACTION_BATTERY_CHANGED })
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        refreshBattery(context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED))
        batteryReceiver = receiver
    }

    private fun refreshBattery(battery: Intent?) {
        val power = context.getSystemService(PowerManager::class.java)
        val level = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) }
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.let { it != 0 } ?: true
        val low = level != null && level in 0 until LOW_BATTERY && !plugged
        val gpsOff = power?.locationPowerSaveMode?.let { it != PowerManager.LOCATION_MODE_NO_CHANGE } == true && power.isPowerSaveMode
        val saving = power?.isPowerSaveMode == true || low || gpsOff
        if (saving == _savingBattery.value) return
        _savingBattery.value = saving
        apply()
    }

    companion object {
        const val UPLOAD_TYPE = "location-history.upload"
        private const val SETTINGS_KEY = "location-recording"
        private const val PAUSE_HOUR_S = 3_600L
        private const val LOW_BATTERY = 15
        private const val ACCOUNT_WAIT_MS = 20_000L
        private val json = Json { ignoreUnknownKeys = true }

        fun points(payload: JsonElement): List<JsonObject> =
            ((payload as? JsonObject)?.get("points") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }
}
