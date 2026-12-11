package app.parchment.lib.vehicles

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.parseIsoMillis
import app.parchment.types.UserVehicle
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The rules of the web's vehicles.store.ts and the glyphs of travel-mode-icons.ts (20f).

enum class VehicleStaleness {
    Unknown, Fresh, Aging, Stale, VeryStale;

    /** Lists treat aging as fresh. */
    val isRecent get() = this == Fresh || this == Aging
}

object Vehicles {
    val TYPES = listOf("car", "truck", "moped", "bike", "e-bike", "scooter", "e-scooter")
    val ENERGY_TYPES = listOf("gas", "diesel", "electric", "hybrid")
    private val DRIVING = setOf("car", "truck", "moped")

    /** Only these take a fuel type. */
    fun isFuelled(type: String) = type in DRIVING

    /** `VEHICLE_ROUTING_MODE`: one active vehicle per mode. */
    fun routingMode(type: String) = if (type in DRIVING) "driving" else "biking"

    fun typeLabel(type: String, t: Translate) = t("settings.vehicles.types.$type")

    fun displayName(vehicle: UserVehicle, t: Translate) = vehicle.name?.takeIf { it.isNotEmpty() } ?: typeLabel(vehicle.type, t)

    /** Under 2 h fresh, under a day aging, under a week stale. */
    fun staleness(vehicle: UserVehicle, now: Long = System.currentTimeMillis()): VehicleStaleness {
        val updated = parseIsoMillis(vehicle.locationUpdatedAt) ?: return VehicleStaleness.Unknown
        val hours = (now - updated) / 3_600_000.0
        return when {
            hours < 2 -> VehicleStaleness.Fresh
            hours < 24 -> VehicleStaleness.Aging
            hours < 168 -> VehicleStaleness.Stale
            else -> VehicleStaleness.VeryStale
        }
    }

    /** Lucide's `CarFront` for cars and mopeds, `Truck` for trucks; every two-wheeler is `Bike`. */
    fun icon(type: String) = when (type) {
        "truck" -> "Truck"
        "car", "moped" -> "CarFront"
        else -> "Bike"
    }

    /** `locatedVehicles`: the vehicles with a known position, as the planner takes them. */
    fun located(vehicles: List<UserVehicle>): List<JsonObject> = vehicles.mapNotNull { vehicle ->
        val point = vehicle.lastKnownLocation ?: return@mapNotNull null
        buildJsonObject {
            put("id", vehicle.id)
            put("type", vehicle.type)
            put("location", buildJsonObject {
                put("lat", point.lat)
                put("lng", point.lng)
            })
            vehicle.energyType?.let { put("energyType", it) }
            vehicle.name?.let { put("name", it) }
        }
    }

    /** Driving first, then biking, each in the order given. */
    fun settingsOrder(vehicles: List<UserVehicle>) = vehicles.sortedBy { if (routingMode(it.type) == "driving") 0 else 1 }

    /** After the server made a new vehicle active, the others of its mode stop being active. */
    fun deactivatingOthers(vehicles: List<UserVehicle>, keeping: UserVehicle): List<UserVehicle> {
        if (!keeping.isActive) return vehicles
        val mode = routingMode(keeping.type)
        return vehicles.map { if (it.id != keeping.id && routingMode(it.type) == mode) it.copy(isActive = false) else it }
    }

    /** `settings.vehicles.location.*`: not set, set, or updated with the short time ago. */
    fun locationLabel(vehicle: UserVehicle, t: Translate, now: Long = System.currentTimeMillis()): String {
        if (vehicle.lastKnownLocation == null) return t("settings.vehicles.location.notSet")
        val updated = parseIsoMillis(vehicle.locationUpdatedAt) ?: return t("settings.vehicles.location.set")
        val minutes = ((now - updated) / 60_000).coerceAtLeast(0)
        val time = when {
            minutes < 1 -> t("settings.vehicles.time.justNow")
            minutes < 60 -> t("settings.vehicles.time.minutesAgo", mapOf("count" to "$minutes"))
            minutes < 1_440 -> t("settings.vehicles.time.hoursAgo", mapOf("count" to "${minutes / 60}"))
            else -> t("settings.vehicles.time.daysAgo", mapOf("count" to "${minutes / 1_440}"))
        }
        return t("settings.vehicles.location.updated", mapOf("time" to time))
    }
}
