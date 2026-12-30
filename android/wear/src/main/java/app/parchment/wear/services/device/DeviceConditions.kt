package app.parchment.wear.services.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the watch is online, on an unmetered network, and charging: what the map and pack downloads wait on. */
class DeviceConditions(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(false)
    private val _unmetered = MutableStateFlow(false)
    private val _charging = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()
    val unmetered: StateFlow<Boolean> = _unmetered.asStateFlow()
    val charging: StateFlow<Boolean> = _charging.asStateFlow()

    init {
        connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)?.let(::onCapabilities)
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onCapabilities(capabilities)
            override fun onLost(network: Network) {
                _online.value = false
                _unmetered.value = false
            }
        })
        val battery = context.applicationContext.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
        }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        battery?.let(::onBattery)
    }

    private fun onCapabilities(capabilities: NetworkCapabilities) {
        _online.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        _unmetered.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun onBattery(intent: Intent) {
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        _charging.value = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }
}
