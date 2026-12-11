package app.parchment.views.debug

import app.parchment.lib.devices.DeviceView
import app.parchment.lib.friends.LocationData
import app.parchment.lib.identity.DeviceEncryption

/** This phone, an iPad, another Pixel and an Android tablet for the Devices tab's screenshots. `secondary` makes the iPad primary and quiet; `no-primary` leaves none. */
object DevicesFixture {
    private const val MINUTE = 60_000L

    fun devices(currentId: String, now: Long, state: String?): List<DeviceView> {
        fun at(lat: Double, lng: Double, ago: Long, battery: Double, charging: Boolean = false) =
            LocationData(lat, lng, accuracy = 12.0, timestamp = (now - ago).toDouble(), battery = battery, batteryCharging = charging)
        return listOf(
            DeviceView(currentId, "android", "phone", "0.1.0", "16", isPrimary = state == null, isCurrent = true, lastSeenAt = now - 40_000,
                info = DeviceEncryption.Info("Sam's Pixel", "Google Pixel 9"), location = at(39.9526, -75.1652, 40_000, 0.82), locationUpdatedAt = now - 40_000),
            DeviceView("fixture-ipad", "ios", "tablet", "0.1.0", "26.1", isPrimary = state == "secondary",
                lastSeenAt = now - if (state == "secondary") 26 * 60 * MINUTE else 3 * MINUTE,
                info = DeviceEncryption.Info("iPad Air 11-inch", "iPad Air 11-inch"), location = at(39.9612, -75.1720, 3 * MINUTE, 0.46, charging = true),
                locationUpdatedAt = now - 3 * MINUTE),
            DeviceView("fixture-tablet", "android", "tablet", "0.1.0", "16", lastSeenAt = now - 5 * 60 * MINUTE,
                info = DeviceEncryption.Info("Sam's Galaxy Tab", "Samsung SM-X710"), location = at(39.9490, -75.1930, 5 * 60 * MINUTE, 0.12),
                locationUpdatedAt = now - 5 * 60 * MINUTE),
            DeviceView("fixture-pixel", "android", "phone", "0.1.0", "16", lastSeenAt = now - 6 * MINUTE,
                info = DeviceEncryption.Info("Sam's Pixel 8a", "Google Pixel 8a"), location = at(39.9440, -75.1560, 6 * MINUTE, 0.58),
                locationUpdatedAt = now - 6 * MINUTE),
        )
    }
}
