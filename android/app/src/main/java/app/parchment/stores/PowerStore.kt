package app.parchment.stores

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.power.BatteryState
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.power.PowerSaverAuto
import app.parchment.lib.power.autoPowerSaver
import app.parchment.lib.power.effectiveSaver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Port of `power.store.ts`: the battery saver chosen, the one the battery calls for, and the system's Battery Saver. */
class PowerStore(context: Context, storage: PreferenceStorage) {
    private val power = context.getSystemService(PowerManager::class.java)

    private val chosen = storage.persisted(
        stringPreferencesKey("power-saver"),
        read = { PowerSaver.from(it) ?: PowerSaver.Off },
        write = { it.id },
    )
    val choice: StateFlow<PowerSaver> = chosen.flow

    private val autoState = storage.json(stringPreferencesKey("power-saver-auto"), PowerSaverAuto())
    val auto: StateFlow<PowerSaverAuto> = autoState.flow

    private val _battery = MutableStateFlow<BatteryState?>(null)
    val battery: StateFlow<BatteryState?> = _battery.asStateFlow()

    private val _systemSaving = MutableStateFlow(power?.isPowerSaveMode == true)
    val systemSaving: StateFlow<Boolean> = _systemSaving.asStateFlow()

    val fromBattery: StateFlow<PowerSaver> = combine(auto, battery, ::autoPowerSaver)
        .stateIn(storage.scope, SharingStarted.Eagerly, autoPowerSaver(auto.value, battery.value))

    val saver: StateFlow<PowerSaver> = combine(choice, fromBattery, systemSaving, ::effectiveSaver)
        .stateIn(storage.scope, SharingStarted.Eagerly, effectiveSaver(choice.value, fromBattery.value, systemSaving.value))

    val saving: StateFlow<Boolean> = saver.map { it != PowerSaver.Off }
        .stateIn(storage.scope, SharingStarted.Eagerly, saver.value != PowerSaver.Off)

    init {
        // App-lifetime receiver: the store lives as long as the process.
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_BATTERY_CHANGED) _battery.value = batteryState(intent)
                _systemSaving.value = power?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(context.applicationContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            ?.let { _battery.value = batteryState(it) }
    }

    fun setChoice(value: PowerSaver) {
        chosen.value = value
    }

    fun updateAuto(change: (PowerSaverAuto) -> PowerSaverAuto) = autoState.update(change)

    private fun batteryState(intent: Intent): BatteryState? {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return BatteryState(level.toDouble() / scale, charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
    }
}
