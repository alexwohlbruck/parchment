package app.parchment.lib.devices

import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import app.parchment.lib.identity.DeviceEncryption
import app.parchment.lib.time.parseIsoMillis
import app.parchment.types.Coordinates
import kotlinx.serialization.Serializable

// The web's lib/devices/devices.ts: opening, ordering and freshness rules for the Devices tab.

/** `GET /devices`'s row, as the server sends it. */
@Serializable
data class DeviceWire(
    val id: String,
    val platform: String,
    val formFactor: String,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val encryptedInfo: String? = null,
    val encryptedLocation: String? = null,
    val locationNonce: String? = null,
    val locationUpdatedAt: String? = null,
    val isPrimary: Boolean = false,
    val lastSeenAt: String? = null,
    val isCurrent: Boolean = false,
)

/** A device with its sealed fields opened. */
data class DeviceView(
    val id: String,
    val platform: String,
    val formFactor: String,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val isPrimary: Boolean = false,
    val isCurrent: Boolean = false,
    val lastSeenAt: Long? = null,
    val info: DeviceEncryption.Info? = null,
    val location: LocationData? = null,
    val locationUpdatedAt: Long? = null,
) {
    val isTablet get() = formFactor == "tablet"

    /** The `friends.devices.kind.*` key naming this kind of device. */
    val kindKey get() = Devices.kindKey(platform, formFactor)
}

/** `usePrimaryNotice`'s `sharedFrom`: the primary the location is shared from, or none. */
sealed interface SharedFrom {
    data class Primary(val device: DeviceView) : SharedFrom

    data object Nowhere : SharedFrom
}

sealed interface DeviceOffer {
    data object NoPrimary : DeviceOffer

    data class Quiet(val primary: DeviceView) : DeviceOffer
}

object Devices {
    const val FRESH_MS = 10 * 60_000L
    const val PRIMARY_QUIET_MS = 24 * 60 * 60_000L
    const val MOVING_REPORT_MS = 60_000L

    /** Anything that won't open reads as "No location yet", never as an error. */
    fun open(wire: DeviceWire, info: (DeviceWire) -> DeviceEncryption.Info, location: (DeviceWire) -> LocationData?): DeviceView {
        val opened = wire.encryptedInfo?.let { runCatching { info(wire) }.getOrNull() }
        val report = if (wire.encryptedLocation != null && wire.locationNonce != null) runCatching { location(wire) }.getOrNull() else null
        return DeviceView(
            wire.id, wire.platform, wire.formFactor, wire.appVersion, wire.osVersion, wire.isPrimary, wire.isCurrent,
            parseIsoMillis(wire.lastSeenAt), opened, report, if (report == null) null else parseIsoMillis(wire.locationUpdatedAt),
        )
    }

    /** This device first, then the primary, then the most recently seen. */
    fun sorted(devices: List<DeviceView>): List<DeviceView> =
        devices.sortedWith(compareBy<DeviceView> { if (it.isCurrent) 0 else if (it.isPrimary) 1 else 2 }.thenByDescending { it.lastSeenAt ?: 0L })

    fun isFresh(device: DeviceView, now: Long) = device.locationUpdatedAt?.let { isFresh(it, now) } == true

    fun isFresh(reportedAt: Long, now: Long) = now - reportedAt < FRESH_MS

    /**
     * The user's other devices with a location; the one in hand is the location dot. With the Friends layer off and the
     * Devices tab closed, only the device whose page is open.
     */
    fun markers(devices: List<DeviceView>, showAll: Boolean, openDeviceId: String?): List<DeviceMarker> = devices.mapNotNull { device ->
        val location = device.location ?: return@mapNotNull null
        val updatedAt = device.locationUpdatedAt ?: return@mapNotNull null
        if (device.isCurrent || !(showAll || device.id == openDeviceId)) return@mapNotNull null
        DeviceMarker(device.id, device.isTablet, device.info?.name?.takeIf { it.isNotEmpty() }, location.coordinates, updatedAt)
    }

    fun isPrimaryQuiet(primary: DeviceView, now: Long) = primary.lastSeenAt?.let { now - it >= PRIMARY_QUIET_MS } ?: true

    fun kindKey(platform: String, formFactor: String) =
        if (platform == "ios") (if (formFactor == "tablet") "ipad" else "iphone") else formFactor

    /** Null until the devices load. */
    fun sharedFrom(devices: List<DeviceView>, loaded: Boolean): SharedFrom? {
        if (!loaded) return null
        return devices.firstOrNull { it.isPrimary }?.let(SharedFrom::Primary) ?: SharedFrom.Nowhere
    }

    /** *When the primary goes away*: offered on any other device while a share is on, never on the primary itself. */
    fun offer(devices: List<DeviceView>, sharing: Boolean, now: Long): DeviceOffer? {
        val current = devices.firstOrNull { it.isCurrent }
        if (!sharing || current == null || current.isPrimary) return null
        val primary = devices.firstOrNull { it.isPrimary } ?: return DeviceOffer.NoPrimary
        return if (isPrimaryQuiet(primary, now)) DeviceOffer.Quiet(primary) else null
    }

    /** Reports riding on other fixes: one a minute while moving, one per stationary refresh while still. */
    fun isReportDue(last: Long?, now: Long, still: Boolean, pushRoute: Boolean): Boolean {
        last ?: return true
        val interval = if (still) FriendLocation.stationaryRefreshMs(pushRoute) else MOVING_REPORT_MS
        return now - last >= interval
    }

    /** `Build.MANUFACTURER` + `Build.MODEL`, the manufacturer dropped when the model already starts with it. */
    fun model(manufacturer: String, model: String): String {
        val maker = manufacturer.replaceFirstChar { it.uppercase() }
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$maker $model"
    }
}

/** One of the user's devices on the map; [name] is null until it is sealed. */
data class DeviceMarker(val id: String, val isTablet: Boolean, val name: String?, val coordinates: Coordinates, val updatedAt: Long)
