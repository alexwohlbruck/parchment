package app.parchment.services.devices

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import app.parchment.lib.friends.LocationData

/** The battery level and charging state that ride along with every friend broadcast and own-device report. */
fun withBattery(context: Context, location: LocationData): LocationData {
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return location
    val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return location
    val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return location.copy(battery = level.toDouble() / scale, batteryCharging = charging)
}
